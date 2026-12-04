use std::collections::HashMap;

use oxc_allocator::IdentBuildHasher;
use oxc_span::Str;

use crate::parser::reader::Reader;

/// NOTE: Currently all of properties are read-only from outside of this module.
/// Even inside of this module, it is not changed after initialized.
#[derive(Debug)]
pub struct State<'a> {
    // Mode flags
    pub unicode_mode: bool,
    pub unicode_sets_mode: bool,
    pub named_capture_groups: bool,
    // Other states
    pub num_of_capturing_groups: u32,
    /// Each group name and the position of its first occurrence among the names.
    pub capturing_group_names: GroupNames<'a>,
}

pub type GroupNames<'a> = HashMap<Str<'a>, u32, IdentBuildHasher>;

type DuplicatedNamedCapturingGroupOffsets = Vec<(u32, u32)>;

impl<'a> State<'a> {
    pub fn new(unicode_mode: bool, unicode_sets_mode: bool) -> Self {
        Self {
            unicode_mode,
            unicode_sets_mode,
            named_capture_groups: false,
            num_of_capturing_groups: 0,
            capturing_group_names: GroupNames::default(),
        }
    }

    pub fn initialize_with_parsing(
        &mut self,
        reader: &mut Reader<'a>,
    ) -> Result<(), DuplicatedNamedCapturingGroupOffsets> {
        let (num_of_left_capturing_parens, capturing_group_names) = parse_capturing_groups(reader)?;

        // In Annex B, this is `false` by default.
        // It is `true`
        // - if `u` or `v` flag is set
        // - or if `GroupName` is found in pattern
        self.named_capture_groups =
            self.unicode_mode || self.unicode_sets_mode || !capturing_group_names.is_empty();

        self.num_of_capturing_groups = num_of_left_capturing_parens;
        self.capturing_group_names = capturing_group_names;

        Ok(())
    }
}

// ---

/// Returns: Result<(num_of_left_parens, capturing_group_names), duplicated_named_capturing_group_offsets>
fn parse_capturing_groups<'a>(
    reader: &mut Reader<'a>,
) -> Result<(u32, GroupNames<'a>), DuplicatedNamedCapturingGroupOffsets> {
    // Count only normal CapturingGroup(named, unnamed)
    //   (?<name>...), (...)
    // IgnoreGroup, and LookaroundAssertions are ignored
    //   (?:...)
    //   (?=...), (?!...), (?<=...), (?<!...)
    let mut num_of_left_capturing_parens = 0;

    // Track all named groups with their depth and alternative path
    let mut named_groups = NamedGroupPaths::default();
    let mut group_names = GroupNames::default();

    // Track alternatives and depth
    let mut tracker = AlternativeTracker::new();

    let mut in_escape = false;
    let mut in_character_class = false;
    while let Some(cp) = reader.peek() {
        if in_escape {
            in_escape = false;
        } else if cp == '\\' as u32 {
            in_escape = true;
        } else if cp == '[' as u32 {
            in_character_class = true;
        } else if cp == ']' as u32 {
            in_character_class = false;
        } else if !in_character_class && cp == '|' as u32 {
            tracker.mark_alternative();
        } else if !in_character_class && cp == ')' as u32 {
            tracker.exit_group();
        } else if !in_character_class && cp == '(' as u32 {
            reader.advance();
            tracker.enter_group();

            // Check for non-capturing groups and lookarounds
            // Note: these still increase depth but don't count as capturing groups
            if reader.eat2('?', ':')
                || reader.eat2('?', '=')
                || reader.eat2('?', '!')
                || reader.eat3('?', '<', '=')
                || reader.eat3('?', '<', '!')
            {
                // Non-capturing group or lookaround - depth already incremented
                continue;
            }

            // Count named or unnamed capturing groups
            num_of_left_capturing_parens += 1;

            // Collect capturing group names
            if reader.eat2('?', '<') {
                let span_start = reader.offset();
                while let Some(ch) = reader.peek() {
                    if ch == '>' as u32 {
                        break;
                    }
                    reader.advance();
                }
                let span_end = reader.offset();

                if reader.eat('>') {
                    let group_name = reader.str(span_start, span_end);
                    let alternative_path = tracker.get_alternative_path();

                    // Check for duplicates with existing groups: the first earlier group of
                    // the same name that cannot participate together with this one.
                    if let Some(existing) =
                        named_groups.first_conflict(group_name, &alternative_path)
                    {
                        // True duplicate - return error
                        return Err(vec![existing, (span_start, span_end)]);
                    }

                    named_groups.insert(group_name, (span_start, span_end), &alternative_path);
                    let next = u32::try_from(group_names.len()).unwrap_or(u32::MAX);
                    group_names.entry(group_name).or_insert(next);

                    continue;
                }
            }

            // Unnamed
            continue;
        }

        reader.advance();
    }

    Ok((num_of_left_capturing_parens, group_names))
}

/// Tracks which alternatives at each depth level have been seen.
/// Used to determine if duplicate named groups are in different alternatives.
#[derive(Debug)]
struct AlternativeTracker {
    /// Current nesting depth
    depth: u32,
    /// Current alternative index at each depth level (stack-based)
    /// Each level represents the alternative index at that nesting depth
    current_alternative: Vec<u32>,
}

impl AlternativeTracker {
    fn new() -> Self {
        Self { depth: 0, current_alternative: vec![0] }
    }

    fn enter_group(&mut self) {
        self.depth += 1;
        while self.current_alternative.len() <= self.depth as usize {
            self.current_alternative.push(0);
        }
    }

    fn exit_group(&mut self) {
        if let Some(alt) = self.current_alternative.get_mut(self.depth as usize) {
            *alt = 0;
        }
        self.depth = self.depth.saturating_sub(1);
    }

    fn mark_alternative(&mut self) {
        if let Some(alt) = self.current_alternative.get_mut(self.depth as usize) {
            *alt += 1;
        }
    }

    fn get_alternative_path(&self) -> Vec<u32> {
        self.current_alternative.iter().take((self.depth + 1) as usize).copied().collect()
    }

    #[cfg(test)]
    fn can_participate(alt1: &[u32], alt2: &[u32]) -> bool {
        let min_len = alt1.len().min(alt2.len());
        // Check as prefixes, if they differ at any level,
        // it means they are in different alternatives, so they can participate together.
        for i in 0..min_len {
            if alt1[i] != alt2[i] {
                return true;
            }
        }
        false
    }
}

/// The alternative paths of the named groups seen so far, as one trie per name.
///
/// Two groups of one name cannot participate together when one path is a prefix of the other
/// ([`AlternativeTracker::can_participate`] is false), so the earlier groups that conflict with
/// a new path are those whose path ends on the new path's walk down the trie, and those below
/// its end. Each node keeps the first group (in source order) ending there and below it.
#[derive(Debug, Default)]
struct NamedGroupPaths<'a> {
    roots: HashMap<Str<'a>, usize, IdentBuildHasher>,
    children: HashMap<(usize, u32), usize>,
    /// Per node: first group whose path ends here, first group whose path passes through.
    nodes: Vec<(u32, u32)>,
    spans: Vec<(u32, u32)>,
}

impl<'a> NamedGroupPaths<'a> {
    fn first_conflict(&self, name: Str<'a>, path: &[u32]) -> Option<(u32, u32)> {
        let mut node = *self.roots.get(&name)?;
        let mut first = u32::MAX;
        let mut reached_end = true;
        for &alternative in path {
            let Some(&child) = self.children.get(&(node, alternative)) else {
                reached_end = false;
                break;
            };
            node = child;
            first = first.min(self.nodes[node].0);
        }
        if reached_end {
            first = first.min(self.nodes[node].1);
        }
        self.spans.get(first as usize).copied()
    }

    fn insert(&mut self, name: Str<'a>, span: (u32, u32), path: &[u32]) {
        let index = u32::try_from(self.spans.len()).unwrap_or(u32::MAX);
        self.spans.push(span);
        let mut node = match self.roots.get(&name) {
            Some(&root) => root,
            None => {
                self.nodes.push((u32::MAX, u32::MAX));
                let root = self.nodes.len() - 1;
                self.roots.insert(name, root);
                root
            }
        };
        let entry = &mut self.nodes[node];
        entry.1 = entry.1.min(index);
        for &alternative in path {
            node = match self.children.get(&(node, alternative)) {
                Some(&child) => child,
                None => {
                    self.nodes.push((u32::MAX, u32::MAX));
                    let child = self.nodes.len() - 1;
                    self.children.insert((node, alternative), child);
                    child
                }
            };
            let entry = &mut self.nodes[node];
            entry.1 = entry.1.min(index);
        }
        let entry = &mut self.nodes[node];
        entry.0 = entry.0.min(index);
    }
}

// ---

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn named_group_paths_match_pairwise_check() {
        let mut seed = 0x9e37_79b9_u32;
        let mut next = move |n: u32| {
            seed ^= seed << 13;
            seed ^= seed >> 17;
            seed ^= seed << 5;
            seed % n
        };
        for _ in 0..300 {
            let mut trie = NamedGroupPaths::default();
            let mut seen: Vec<(Str<'static>, Vec<u32>, (u32, u32))> = Vec::new();
            for i in 0..40 {
                let name = if next(2) == 0 { Str::from("a") } else { Str::from("b") };
                let path: Vec<u32> = (0..=next(4)).map(|_| next(3)).collect();
                let expected = seen
                    .iter()
                    .find(|(n, p, _)| *n == name && !AlternativeTracker::can_participate(p, &path))
                    .map(|(_, _, span)| *span);
                assert_eq!(trie.first_conflict(name, &path), expected);
                trie.insert(name, (i, i + 1), &path);
                seen.push((name, path, (i, i + 1)));
            }
        }
    }

    #[test]
    fn count_capturing_groups() {
        for (source_text, expected) in [
            ("()", (1, 0)),
            (r"\1()", (1, 0)),
            ("(foo)", (1, 0)),
            ("(foo)(bar)", (2, 0)),
            ("(foo(bar))", (2, 0)),
            ("(foo)[(bar)]", (1, 0)),
            (r"(foo)\(bar\)", (1, 0)),
            ("(foo)(?<n>bar)", (2, 1)),
            ("(foo)(?=...)(?!...)(?<=...)(?<!...)(?:...)", (1, 0)),
            ("(foo)(?<n>bar)(?<nn>baz)", (3, 2)),
            ("(?<n>.)(?<m>.)|(?<n>..)|(?<m>.)", (4, 2)),
            ("(?<n>.)(?<m>.)|(?:..)|(?<m>.)", (3, 2)),
            // Test exit_group reset behavior: consecutive groups at same depth
            ("((?<a>x))((?<b>y))|(?<c>z)", (5, 3)), // 2 outer groups + 2 inner named + 1 named = 5 total
            ("((?<a>x))|((?<a>y))", (4, 1)), // 2 outer + 2 inner named = 4 total, 1 unique name
            // Nested groups with alternatives
            ("((?<a>x)|((?<a>y)))", (4, 1)), // 1 outer + 1 named + 1 inner + 1 named = 4 total
            ("(((?<a>x))|((?<b>y)))|(((?<a>z))|((?<b>w)))", (10, 2)), // Complex nesting
        ] {
            let mut reader = Reader::initialize(source_text, true, false).unwrap();

            let (num_of_left_capturing_parens, capturing_group_names) =
                parse_capturing_groups(&mut reader).unwrap();

            let actual = (num_of_left_capturing_parens, capturing_group_names.len());
            assert_eq!(expected, actual, "{source_text}");
        }
    }

    #[test]
    fn duplicated_named_capturing_groups() {
        for source_text in [
            "(?<n>.)(?<n>..)",
            "(?<n>.(?<n>..))",
            "|(?<n>.(?<n>..))",
            "(?<m>.)|(?<n>.(?<n>..))",
            // Test consecutive groups with same name in same alternative (should be error)
            "((?<a>x))((?<a>y))((?<a>z))",
            "(?<n>a)((?<n>b))",
        ] {
            let mut reader = Reader::initialize(source_text, true, false).unwrap();

            assert!(parse_capturing_groups(&mut reader).is_err(), "{source_text}");
        }
    }
}
