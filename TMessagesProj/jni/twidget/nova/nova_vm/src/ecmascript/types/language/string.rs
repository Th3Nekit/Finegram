// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.

include!(concat!(env!("OUT_DIR"), "/builtin_strings.rs"));
mod data;
pub(crate) mod search;

use crate::width::usize_from_i64;
pub(crate) use data::*;

pub use small_string::SmallString;

use core::hash::Hash;
use std::borrow::Cow;

use crate::{
    ecmascript::{
        Agent, Primitive, PropertyDescriptor, PropertyKey, SMALL_STRING_DISCRIMINANT,
        STRING_DISCRIMINANT, SmallInteger, Value, primitive_handle, primitive_value,
    },
    engine::{Bindable, HeapRootData, HeapRootRef, NoGcScope, Rootable, Scoped},
    heap::{
        ArenaAccess, BaseIndex, CompactionLists, CreateHeapData, Heap, HeapIndexHandle,
        HeapMarkAndSweep, HeapSweepWeakReference, StringHeapAccess, WorkQueues, arena_vec_access,
    },
};

use crate::table::HashTable;
use wtf8::{CodePoint, Wtf8Buf, Wtf8Str};

/// ### [6.1.4 The String Type](https://tc39.es/ecma262/#sec-ecmascript-language-types-string-type)
///
/// Heap-allocated [String] data. Accessing the data must be done through the
/// [Agent].
///
/// ## Ordering
///
/// HeapString implements the Ord trait, but it does not sort the
/// heap-allocated strings into lexicographic order.
#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Hash)]
#[repr(transparent)]
pub struct HeapString<'a>(BaseIndex<'a, StringRecord>);
primitive_handle!(HeapString, String);
primitive_value!(SmallString);
arena_vec_access!(HeapString, StringRecord, strings, StringRecord);

impl HeapString<'_> {
    /// Get the byte length of the heap-allocated String.
    pub fn len(self, agent: &Agent) -> usize {
        self.get(agent).len()
    }

    /// Covert the heap-allocated String into UTF-8.
    pub fn to_string_lossy(self, agent: &Agent) -> Cow<'_, str> {
        self.get(agent).to_string_lossy()
    }

    /// Get the heap-allocated String as UTF-8 if it is valid.
    pub fn as_str(self, agent: &Agent) -> Option<&str> {
        self.get(agent).as_str()
    }
}

/// ### [6.1.4 The String Type](https://tc39.es/ecma262/#sec-ecmascript-language-types-string-type)
///
/// The String type is the set of all ordered sequences of zero or more 16-bit
/// unsigned integer values (“elements”) up to a maximum length of 2**53 - 1
/// elements. The String type is generally used to represent textual data in a
/// running ECMAScript program, in which case each element in the String is
/// treated as a UTF-16 code unit value. Each element is regarded as occupying
/// a position within the sequence. These positions are indexed with
/// non-negative integers. The first element (if any) is at index 0, the next
/// element (if any) at index 1, and so on. The length of a String is the
/// number of elements (i.e., 16-bit values) within it. The empty String has
/// length zero and therefore contains no elements.
///
/// ## Internal representation
///
/// For ECMAScript programs the String type looks like UTF-16 (or WTF-16)
/// encoded data. In actual reality, Strings in the engine are stored as UTF-8
/// (or [WTF-8](https://simonsapin.github.io/wtf-8/)). ECMAScript facing APIs
/// that expose implementation details about Strings, such as
/// `String.prototype.indexOf`, adapt their output to show the result as if the
/// String was internally UTF-16.
///
/// The String type additionally has a short-string optimisation implemented:
/// all strings less than 7 bytes in length are stored directly in the String
/// value instead of being allocated on the heap.
///
/// ## Ordering
///
/// String implements the Ord trait, but it does not sort heap-allocated
/// strings into lexicographic order.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, PartialOrd, Ord, Bindable)]
#[repr(u8)]
pub enum String<'a> {
    /// WTF-8 string on the heap. Accessing the data can only be done through
    /// the Agent. ECMAScript specification compliant WTF-16 indexing is
    /// implemented through an index mapping.
    String(HeapString<'a>) = STRING_DISCRIMINANT,
    /// 7-byte WTF-8 string on the stack. End of the string is determined by the
    /// first 0xFF byte in the data. WTF-16 indexing is calculated on demand
    /// from the data.
    SmallString(SmallString) = SMALL_STRING_DISCRIMINANT,
}
#[derive(Debug, Clone, Copy)]
#[repr(u8)]
pub(crate) enum StringRootRepr {
    SmallString(SmallString) = SMALL_STRING_DISCRIMINANT,
    HeapRef(HeapRootRef) = 0x80,
}

impl<'a> From<String<'a>> for Value<'a> {
    #[inline(always)]
    fn from(value: String<'a>) -> Self {
        match value {
            String::String(s) => Self::String(s),
            String::SmallString(s) => Self::SmallString(s),
        }
    }
}
impl<'a> From<String<'a>> for Option<HeapRootData> {
    #[inline(always)]
    fn from(value: String<'a>) -> Self {
        match value {
            String::String(s) => Some(HeapRootData::from(s)),
            String::SmallString(_) => None,
        }
    }
}
impl<'a> TryFrom<Value<'a>> for String<'a> {
    type Error = ();
    fn try_from(value: Value<'a>) -> Result<Self, Self::Error> {
        match value {
            Value::String(x) => Ok(String::String(x)),
            Value::SmallString(x) => Ok(String::SmallString(x)),
            _ => Err(()),
        }
    }
}
impl TryFrom<HeapRootData> for String<'_> {
    type Error = ();
    #[inline]
    fn try_from(value: HeapRootData) -> Result<Self, Self::Error> {
        match value {
            HeapRootData::String(data) => Ok(Self::String(data)),
            _ => Err(()),
        }
    }
}
impl<'a> From<String<'a>> for Primitive<'a> {
    fn from(value: String<'a>) -> Self {
        match value {
            String::String(x) => Self::String(x),
            String::SmallString(x) => Self::SmallString(x),
        }
    }
}
impl<'a> TryFrom<Primitive<'a>> for String<'a> {
    type Error = ();
    fn try_from(value: Primitive<'a>) -> Result<Self, Self::Error> {
        match value {
            Primitive::String(x) => Ok(String::String(x)),
            Primitive::SmallString(x) => Ok(String::SmallString(x)),
            _ => Err(()),
        }
    }
}

impl<'a> From<HeapString<'a>> for String<'a> {
    fn from(value: HeapString<'a>) -> Self {
        String::String(value)
    }
}

impl<'a> TryFrom<String<'a>> for HeapString<'a> {
    type Error = ();

    fn try_from(value: String<'a>) -> Result<Self, Self::Error> {
        match value {
            String::String(s) => Ok(s),
            _ => Err(()),
        }
    }
}

impl TryFrom<&str> for String<'static> {
    type Error = ();
    fn try_from(value: &str) -> Result<Self, Self::Error> {
        SmallString::try_from(value).map(String::SmallString)
    }
}

impl TryFrom<Wtf8Str<'_>> for String<'static> {
    type Error = ();
    fn try_from(value: Wtf8Str<'_>) -> Result<Self, Self::Error> {
        SmallString::try_from(value).map(String::SmallString)
    }
}

impl From<CodePoint> for String<'static> {
    fn from(value: CodePoint) -> Self {
        Self::from_code_point(value)
    }
}

impl From<SmallString> for String<'static> {
    fn from(value: SmallString) -> Self {
        Self::SmallString(value)
    }
}

impl<'a> TryFrom<String<'a>> for SmallString {
    type Error = ();

    fn try_from(value: String<'a>) -> Result<Self, Self::Error> {
        match value {
            String::SmallString(s) => Ok(s),
            _ => Err(()),
        }
    }
}

impl<'a> String<'a> {
    /// The empty string `""`.
    pub const EMPTY_STRING: String<'static> = String::from_small_string("");

    /// Scope a stack-only String. Stack-only Strings do not need to store any
    /// data on the heap, hence scoping them is effectively a no-op. These
    /// Strings are also not concerned with the garbage collector.
    ///
    /// ## Panics
    ///
    /// If the String is not stack-only, this method will panic.
    pub const fn scope_static(self) -> Scoped<'static, String<'static>> {
        let key_root_repr = match self {
            String::SmallString(s) => StringRootRepr::SmallString(s),
            _ => panic!("String required rooting"),
        };
        Scoped::from_root_repr(key_root_repr)
    }

    /// Returns true if this is the empty string `""`.
    pub fn is_empty_string(self) -> bool {
        self == Self::EMPTY_STRING
    }

    /// Converts the string into a PropertyKey without checking for numeric
    /// strings.
    ///
    /// This will cause erroneous behaviour if the string is eg. `"0"`.
    pub const fn to_property_key(self) -> PropertyKey<'a> {
        match self {
            String::String(data) => PropertyKey::String(data),
            String::SmallString(data) => PropertyKey::SmallString(data),
        }
    }

    /// # Panics
    /// If `message` is longer than 7 bytes.
    pub const fn from_small_string(message: &'static str) -> String<'static> {
        assert!(
            message.len() < 8 && (message.is_empty() || message.as_bytes()[message.len() - 1] != 0)
        );
        String::SmallString(SmallString::from_str_const(message))
    }

    /// Concatenate a list of JavaScript strings together.
    pub fn concat<'gc>(
        agent: &mut Agent,
        strings: impl AsRef<[Self]>,
        gc: NoGcScope<'gc, '_>,
    ) -> String<'gc> {
        // We use this status enum so we can reuse one of the heap string inputs
        // if the output would be identical, and so we don't allocate at all
        // until it's clear we need a new heap string.
        enum Status<'a> {
            Empty,
            ExistingString(HeapString<'a>),
            SmallString { data: [u8; 7], len: usize },
            String(Wtf8Buf),
        }
        let strings = strings.as_ref();
        if let [left, right] = strings {
            if left.is_empty_string() {
                return right.unbind().bind(gc);
            }
            if right.is_empty_string() {
                return left.unbind().bind(gc);
            }
        }
        // More text appended to a string that a concatenation made, the step
        // of every loop that builds text: the result shares the left string's
        // text and continues its hash, and copies and hashes only what is
        // added.
        if let [String::String(left), right] = strings
            && !right.is_empty_string()
            && left.get(agent).is_being_built()
        {
            // Only looked at when a trail surrogate could follow, so that the
            // left string's text is not joined to learn how it ends.
            let joins_surrogate_pair = right.as_wtf8_(agent).initial_trail_surrogate().is_some()
                && left.get(agent).as_wtf8().final_lead_surrogate().is_some();
            if !joins_surrogate_pair {
                return agent
                    .heap
                    .alloc_appended(left.unbind(), right.unbind())
                    .bind(gc);
            }
        }
        // Text put before a string that a concatenation made, the step of a
        // loop that builds text from its end: as above, at the other end.
        // The left string is not being built, so its text is at hand.
        if let [left, String::String(right)] = strings
            && !left.is_empty_string()
            && right.get(agent).is_being_built()
        {
            // As above: the right string's text is joined to learn how it
            // starts only when a lead surrogate could come before it.
            let joins_surrogate_pair = left.as_wtf8_(agent).final_lead_surrogate().is_some()
                && right
                    .get(agent)
                    .as_wtf8()
                    .initial_trail_surrogate()
                    .is_some();
            if !joins_surrogate_pair {
                return agent
                    .heap
                    .alloc_prepended(left.unbind(), right.unbind())
                    .bind(gc);
            }
        }
        // Two strings, as most concatenations are: the heap is asked for
        // the string of both, whose hash follows from the left one's, and
        // puts the text together only where it has no such string yet.
        if let [left, right] = strings
            && !left.is_empty_string()
            && !right.is_empty_string()
        {
            let (left_text, right_text) = (left.as_wtf8_(agent), right.as_wtf8_(agent));
            if left_text.len() + right_text.len() > 7
                && !(right_text.initial_trail_surrogate().is_some()
                    && left_text.final_lead_surrogate().is_some())
            {
                return agent
                    .heap
                    .alloc_joined(left.unbind(), right.unbind(), LONG_CONCATENATION)
                    .bind(gc);
            }
        }
        let mut status = if strings.len() > 1 {
            let len = strings.iter().fold(0usize, |a, s| a + s.len_(agent));
            if len > 7 {
                Status::String(Wtf8Buf::with_capacity(len))
            } else {
                Status::Empty
            }
        } else {
            Status::Empty
        };

        fn push_string_to_wtf8(agent: &Agent, buf: &mut Wtf8Buf, string: String) {
            match string {
                String::String(s) => {
                    buf.push_wtf8(s.get(agent).as_wtf8());
                }
                String::SmallString(s) => {
                    buf.push_wtf8(s.as_wtf8());
                }
            }
        }

        for string in strings {
            if string.is_empty_string() {
                continue;
            }

            match &mut status {
                Status::Empty => {
                    status = match string {
                        String::SmallString(smstr) => Status::SmallString {
                            data: *smstr.data(),
                            len: smstr.len(),
                        },
                        String::String(idx) => Status::ExistingString(*idx),
                    };
                }
                Status::ExistingString(s) => {
                    let s = *s;
                    let mut result =
                        Wtf8Buf::with_capacity(s.get(agent).len() + string.len_(agent));
                    result.push_wtf8(s.get(agent).as_wtf8());
                    push_string_to_wtf8(agent, &mut result, *string);
                    status = Status::String(result)
                }
                Status::SmallString { data, len } => {
                    let string_len = string.len_(agent);
                    let joins_surrogate_pair = Wtf8Str::from_wtf8_bytes(&data[..*len])
                        .final_lead_surrogate()
                        .is_some()
                        && string.as_wtf8_(agent).initial_trail_surrogate().is_some();
                    if *len + string_len <= 7 && !joins_surrogate_pair {
                        let String::SmallString(smstr) = string else {
                            unreachable!()
                        };
                        data[*len..(*len + string_len)]
                            .copy_from_slice(&smstr.data()[..string_len]);
                        *len += string_len;
                    } else {
                        let mut result = Wtf8Buf::with_capacity(*len + string_len);
                        result.push_wtf8(Wtf8Str::from_wtf8_bytes(&data[..*len]));
                        push_string_to_wtf8(agent, &mut result, *string);
                        status = Status::String(result);
                    }
                }
                Status::String(buffer) => push_string_to_wtf8(agent, buffer, *string),
            }
        }

        match status {
            Status::Empty => String::EMPTY_STRING,
            Status::ExistingString(idx) => String::String(idx.bind(gc)),
            Status::SmallString { data, len } => {
                SmallString::from_wtf8(Wtf8Str::from_wtf8_bytes(&data[..len])).into()
            }
            Status::String(string) if string.len() >= LONG_CONCATENATION => {
                agent.heap.alloc_concatenation(string).bind(gc)
            }
            Status::String(string) => agent.heap.create(string).bind(gc),
        }
    }

    /// The WTF-8 byte range of the UTF-16 range from `from` to `to`, where
    /// `from < to <= utf16_len`, with the trail surrogate before it when
    /// `from` is inside a surrogate pair and the lead surrogate after it when
    /// `to` is.
    fn utf16_range_to_wtf8(
        self,
        agent: &impl StringHeapAccess,
        from: usize,
        to: usize,
        utf16_len: usize,
    ) -> (Option<CodePoint>, usize, usize, Option<CodePoint>) {
        let (start, leading_trail) = match self.utf8_index_(agent, from) {
            Some(start) => (start, None),
            None => {
                let pair_start = self
                    .utf8_index_(agent, from - 1)
                    .expect("a trail surrogate follows its lead");
                (pair_start + 4, Some(self.char_code_at_(agent, from)))
            }
        };
        let (end, trailing_lead) = if to == utf16_len {
            (self.len_(agent), None)
        } else {
            match self.utf8_index_(agent, to) {
                Some(end) => (end, None),
                None => {
                    let pair_start = self
                        .utf8_index_(agent, to - 1)
                        .expect("a trail surrogate follows its lead");
                    (pair_start, Some(self.char_code_at_(agent, to - 1)))
                }
            }
        };
        (leading_trail, start, end, trailing_lead)
    }

    /// The substring from UTF-16 index `from` to `to`. An index inside a
    /// surrogate pair keeps the half of the pair inside the range as a lone
    /// surrogate.
    ///
    /// ## Panics
    ///
    /// If `to` is greater than the UTF-16 length of the string.
    pub(crate) fn utf16_substring<'gc>(
        self,
        agent: &mut Agent,
        from: usize,
        to: usize,
        gc: NoGcScope<'gc, '_>,
    ) -> String<'gc> {
        if from >= to {
            return String::EMPTY_STRING;
        }
        let utf16_len = self.utf16_len_(agent);
        assert!(to <= utf16_len);
        if from == 0 && to == utf16_len {
            return self.unbind().bind(gc);
        }
        let (leading_trail, start, end, trailing_lead) =
            self.utf16_range_to_wtf8(agent, from, to, utf16_len);
        let middle = self.as_wtf8_(agent).slice(start, end);
        if leading_trail.is_none() && trailing_lead.is_none() {
            if let Ok(small) = String::try_from(middle) {
                return small;
            }
            // The text is in the heap as it is: looked up there, and copied
            // only if no string has it yet. (A text too long for a
            // SmallString is not part of one.)
            if let String::String(source) = self {
                return agent
                    .heap
                    .alloc_wtf8_slice(source.unbind(), start, end)
                    .bind(gc);
            }
        }
        let mut buf = Wtf8Buf::with_capacity(middle.len() + 6);
        if let Some(trail) = leading_trail {
            buf.push(trail);
        }
        buf.push_wtf8(middle);
        if let Some(lead) = trailing_lead {
            buf.push(lead);
        }
        agent.heap.create(buf).bind(gc)
    }

    /// Appends the substring from UTF-16 index `from` to `to` (clamped to the
    /// length) to `buf`, like [`String::utf16_substring`].
    pub(crate) fn push_utf16_substring(
        self,
        agent: &impl StringHeapAccess,
        buf: &mut Wtf8Buf,
        from: usize,
        to: usize,
    ) {
        let utf16_len = self.utf16_len_(agent);
        let to = to.min(utf16_len);
        if from >= to {
            return;
        }
        let (leading_trail, start, end, trailing_lead) =
            self.utf16_range_to_wtf8(agent, from, to, utf16_len);
        if let Some(trail) = leading_trail {
            buf.push(trail);
        }
        buf.push_wtf8(self.as_wtf8_(agent).slice(start, end));
        if let Some(lead) = trailing_lead {
            buf.push(lead);
        }
    }

    /// The substring from byte `start` to byte `end`, each moved back to the
    /// start of the code point it is in.
    pub(crate) fn wtf8_substring_<'gc>(
        self,
        agent: &mut Agent,
        start: usize,
        end: usize,
        gc: NoGcScope<'gc, '_>,
    ) -> String<'gc> {
        let wtf8 = self.as_wtf8_(agent);
        let code_point_start = |mut index: usize| {
            let bytes = wtf8.as_bytes();
            index = index.min(bytes.len());
            while index > 0 && index < bytes.len() && bytes[index] & 0xC0 == 0x80 {
                index -= 1;
            }
            index
        };
        let start = code_point_start(start);
        let end = code_point_start(end).max(start);
        let substring = wtf8.slice(start, end);
        if let Ok(small) = String::try_from(substring) {
            return small;
        }
        if let String::String(source) = self {
            return agent
                .heap
                .alloc_wtf8_slice(source.unbind(), start, end)
                .bind(gc);
        }
        let mut buf = Wtf8Buf::with_capacity(substring.len());
        buf.push_wtf8(substring);
        agent.heap.create(buf).bind(gc)
    }

    /// The WTF-8 bytes of `search` can stand for its code units in a byte
    /// search unless it starts with a trail surrogate or ends with a lead
    /// surrogate: those can be one half of a surrogate pair in a string.
    pub(crate) fn searchable_as_bytes(search: Wtf8Str) -> bool {
        search.initial_trail_surrogate().is_none() && search.final_lead_surrogate().is_none()
    }

    fn to_utf16_vec(self, agent: &impl StringHeapAccess) -> Vec<u16> {
        self.as_wtf8_(agent).to_ill_formed_utf16().collect()
    }

    /// ### [6.1.4.1 StringIndexOf ( string, searchValue, fromIndex )](https://tc39.es/ecma262/#sec-stringindexof)
    ///
    /// The first UTF-16 index at or after `from` where `search` occurs.
    pub(crate) fn index_of_(
        self,
        agent: &impl StringHeapAccess,
        search: String,
        from: usize,
    ) -> Option<usize> {
        let len = self.utf16_len_(agent);
        let search_len = search.utf16_len_(agent);
        if search_len == 0 {
            return (from <= len).then_some(from);
        }
        if from >= len || search_len > len - from {
            return None;
        }
        let needle = search.as_wtf8_(agent);
        if !Self::searchable_as_bytes(needle) {
            let haystack = self.to_utf16_vec(agent);
            let needle = search.to_utf16_vec(agent);
            return search::find(&haystack[from..], &needle).map(|index| from + index);
        }
        let start = match self.utf8_index_(agent, from) {
            Some(start) => start,
            None => {
                self.utf8_index_(agent, from - 1)
                    .expect("a trail surrogate follows its lead")
                    + 4
            }
        };
        let haystack = self.as_bytes_(agent);
        search::find(&haystack[start..], needle.as_bytes())
            .map(|index| self.utf16_index_(agent, start + index))
    }

    /// ### [6.1.4.2 StringLastIndexOf ( string, searchValue, fromIndex )](https://tc39.es/ecma262/#sec-stringlastindexof)
    ///
    /// The last UTF-16 index at or before `from` where `search` occurs.
    pub(crate) fn last_index_of_(
        self,
        agent: &impl StringHeapAccess,
        search: String,
        from: usize,
    ) -> Option<usize> {
        let len = self.utf16_len_(agent);
        let search_len = search.utf16_len_(agent);
        if search_len > len {
            return None;
        }
        let from = from.min(len - search_len);
        if search_len == 0 {
            return Some(from);
        }
        let needle = search.as_wtf8_(agent);
        if !Self::searchable_as_bytes(needle) {
            let haystack = self.to_utf16_vec(agent);
            let needle = search.to_utf16_vec(agent);
            return search::rfind(&haystack[..from + needle.len()], &needle);
        }
        let start = match self.utf8_index_(agent, from) {
            Some(start) => start,
            None => self
                .utf8_index_(agent, from - 1)
                .expect("a trail surrogate follows its lead"),
        };
        let haystack = self.as_bytes_(agent);
        let end = (start + needle.len()).min(haystack.len());
        search::rfind(&haystack[..end], needle.as_bytes())
            .map(|index| self.utf16_index_(agent, index))
    }

    /// True if `search` occurs at UTF-16 index `at`.
    pub(crate) fn has_substring_at_(
        self,
        agent: &impl StringHeapAccess,
        search: String,
        at: usize,
    ) -> bool {
        let len = self.utf16_len_(agent);
        let search_len = search.utf16_len_(agent);
        if search_len == 0 {
            return at <= len;
        }
        if at >= len || search_len > len - at {
            return false;
        }
        let needle = search.as_wtf8_(agent);
        if !Self::searchable_as_bytes(needle) {
            let haystack = self.to_utf16_vec(agent);
            return haystack[at..at + search_len]
                .iter()
                .copied()
                .eq(needle.to_ill_formed_utf16());
        }
        match self.utf8_index_(agent, at) {
            Some(start) => self.as_bytes_(agent)[start..].starts_with(needle.as_bytes()),
            None => false,
        }
    }

    /// Byte length of the string.
    #[inline(always)]
    pub fn len(self, agent: &Agent) -> usize {
        self.len_(agent)
    }

    #[inline]
    pub(crate) fn len_(self, agent: &impl StringHeapAccess) -> usize {
        match self {
            String::String(s) => s.get(agent).len(),
            String::SmallString(s) => s.len(),
        }
    }

    /// Whether appending to the string continues a text that is being built
    /// ([`StringRecord::appended`]).
    pub(crate) fn is_being_built_(self, agent: &impl StringHeapAccess) -> bool {
        match self {
            String::String(s) => s.get(agent).is_being_built(),
            String::SmallString(_) => false,
        }
    }

    /// UTF-16 length of the string.
    #[inline(always)]
    pub fn utf16_len(self, agent: &Agent) -> usize {
        self.utf16_len_(agent)
    }

    pub(crate) fn utf16_len_(self, agent: &impl StringHeapAccess) -> usize {
        match self {
            String::String(s) => s.get(agent).utf16_len(),
            String::SmallString(s) => s.utf16_len(),
        }
    }

    #[inline(always)]
    /// Get the WTF-16 code unit at a given WTF-16 code unit index.
    ///
    /// This is equivalent to the JavaScript `string.charCodeAt(idx)` method.
    pub fn char_code_at(self, agent: &Agent, idx: usize) -> CodePoint {
        self.char_code_at_(agent, idx)
    }

    pub(crate) fn char_code_at_(self, agent: &impl StringHeapAccess, idx: usize) -> CodePoint {
        match self {
            String::String(s) => s.get(agent).char_code_at(idx),
            String::SmallString(s) => s.char_code_at(idx),
        }
    }

    #[inline(always)]
    /// Get the CodePoint at a given WTF-16 code unit index.
    ///
    /// This is equivalent to the JavaScript `string.codePointAt(idx)` method.
    pub fn code_point_at(self, agent: &Agent, utf16_idx: usize) -> CodePoint {
        self.code_point_at_(agent, utf16_idx)
    }

    pub(crate) fn code_point_at_(
        self,
        agent: &impl StringHeapAccess,
        utf16_idx: usize,
    ) -> CodePoint {
        match self {
            String::String(s) => s.get(agent).code_point_at(utf16_idx),
            String::SmallString(s) => s.code_point_at(utf16_idx),
        }
    }

    /// Returns the corresponding UTF-8 index for a UTF-16 index into the
    /// string, or `None` if the UTF-16 index is the second code unit in a
    /// surrogate pair.
    ///
    /// # Panics
    ///
    /// This function panics if `utf16_idx` is greater (but not equal) than the
    /// UTF-16 string length.
    #[inline(always)]
    pub fn utf8_index(self, agent: &Agent, utf16_idx: usize) -> Option<usize> {
        self.utf8_index_(agent, utf16_idx)
    }

    pub(crate) fn utf8_index_(
        self,
        agent: &impl StringHeapAccess,
        utf16_idx: usize,
    ) -> Option<usize> {
        match self {
            String::String(s) => s.get(agent).utf8_index(utf16_idx),
            String::SmallString(s) => s.utf8_index(utf16_idx),
        }
    }

    /// Returns the corresponding UTF-16 index for a UTF-8 index into the
    /// string.
    ///
    /// # Panics
    ///
    /// This function panics if `utf8_idx` isn't at a UTF-8 code point boundary,
    /// or if it is past the end (but not *at* the end) of the UTF-8 string.
    #[inline(always)]
    pub fn utf16_index(self, agent: &Agent, utf8_idx: usize) -> usize {
        self.utf16_index_(agent, utf8_idx)
    }

    pub(crate) fn utf16_index_(self, agent: &impl StringHeapAccess, utf8_idx: usize) -> usize {
        match self {
            String::String(s) => s.get(agent).utf16_index(utf8_idx),
            String::SmallString(s) => s.utf16_index(utf8_idx),
        }
    }

    /// Get the String value as a UTF-8 string slice.
    ///
    /// ## Safety
    ///
    /// The method is safe assuming that the caller has properly bound the
    /// `String` value to the garbage collector lifetime:
    ///
    /// ```rust,ignore
    /// let string = string.bind(gc.nogc());
    /// ```
    ///
    /// If the string has not been properly bound (and is not internally a
    /// static string) then garbage collection may deallocate the backing data,
    /// causing the string slice to dangle.
    #[inline(always)]
    pub fn to_string_lossy<'r>(&'r self, agent: &'r Agent) -> Cow<'r, str> {
        self.to_string_lossy_(agent)
    }

    #[allow(clippy::wrong_self_convention)]
    pub(crate) fn to_string_lossy_<'r>(&'r self, agent: &'r impl StringHeapAccess) -> Cow<'r, str> {
        match self {
            String::String(s) => s.get(agent).to_string_lossy(),
            String::SmallString(s) => s.to_string_lossy(),
        }
    }

    /// Return the string as a UTF-8 `&str` slice. This does not copy the data.
    ///
    /// Returns `None` if the string is not valid UTF-8.
    #[inline(always)]
    pub fn as_str<'r>(&'r self, agent: &'r Agent) -> Option<&'r str> {
        self.as_str_(agent)
    }

    pub(crate) fn as_str_<'r>(&'r self, agent: &'r impl StringHeapAccess) -> Option<&'r str> {
        match self {
            String::String(s) => s.get(agent).as_str(),
            String::SmallString(s) => s.as_str(),
        }
    }

    /// Get the String data as a WTF-8 slice.
    #[inline(always)]
    pub fn as_wtf8<'r>(&'r self, agent: &'r Agent) -> Wtf8Str<'r> {
        self.as_wtf8_(agent)
    }

    #[inline]
    pub(crate) fn as_wtf8_<'r>(&'r self, agent: &'r impl StringHeapAccess) -> Wtf8Str<'r> {
        match self {
            String::String(s) => s.get(agent).as_wtf8(),
            String::SmallString(s) => s.as_wtf8(),
        }
    }

    /// Get the String data as a byte slice.
    #[inline(always)]
    pub fn as_bytes<'r>(&'r self, agent: &'r Agent) -> &'r [u8] {
        self.as_bytes_(agent)
    }

    pub(crate) fn as_bytes_<'r>(&'r self, agent: &'r impl StringHeapAccess) -> &'r [u8] {
        match self {
            String::String(s) => s.get(agent).as_bytes(),
            String::SmallString(s) => s.as_bytes(),
        }
    }

    /// If x and y have the same length and the same code units in the same
    /// positions, return true; otherwise, return false.
    #[inline(always)]
    pub fn eq(agent: &Agent, x: Self, y: Self) -> bool {
        Self::eq_(agent, x, y)
    }

    pub(crate) fn eq_(agent: &impl StringHeapAccess, x: Self, y: Self) -> bool {
        match (x, y) {
            (Self::String(x), Self::String(y)) => {
                let x = &x.unbind().get(agent);
                let y = &y.unbind().get(agent);
                x == y
            }
            (Self::SmallString(x), Self::SmallString(y)) => x == y,
            // The string heap guarantees that small strings must never equal
            // heap strings.
            _ => false,
        }
    }

    pub(crate) fn get_property_descriptor(
        self,
        agent: &mut Agent,
        property_key: PropertyKey,
    ) -> Option<PropertyDescriptor<'static>> {
        if property_key == BUILTIN_STRING_MEMORY.length.into() {
            let smi = SmallInteger::try_from(self.utf16_len_(agent) as u64)
                .expect("String length is over MAX_SAFE_INTEGER");
            Some(PropertyDescriptor {
                value: Some(super::Number::from(smi).into()),
                writable: Some(false),
                get: None,
                set: None,
                enumerable: Some(false),
                configurable: Some(false),
            })
        } else if let PropertyKey::Integer(index) = property_key {
            let index = index.into_i64();
            if index >= 0 && usize_from_i64(index) < self.utf16_len_(agent) {
                let ch = self.char_code_at_(agent, usize_from_i64(index));
                Some(PropertyDescriptor {
                    value: Some(SmallString::from_code_point(ch).into()),
                    writable: Some(false),
                    get: None,
                    set: None,
                    enumerable: Some(true),
                    configurable: Some(false),
                })
            } else {
                None
            }
        } else {
            None
        }
    }

    pub(crate) fn get_property_value(
        self,
        agent: &mut Agent,
        property_key: PropertyKey,
    ) -> Option<Value<'a>> {
        if property_key == BUILTIN_STRING_MEMORY.length.into() {
            let smi = SmallInteger::try_from(self.utf16_len_(agent) as u64)
                .expect("String length is over MAX_SAFE_INTEGER");
            Some(super::Number::from(smi).into())
        } else if let PropertyKey::Integer(index) = property_key {
            let index = index.into_i64();
            if index >= 0 && usize_from_i64(index) < self.utf16_len_(agent) {
                let ch = self.char_code_at_(agent, usize_from_i64(index));
                Some(SmallString::from_code_point(ch).into())
            } else {
                None
            }
        } else {
            None
        }
    }
}

impl<'gc> String<'gc> {
    /// Create a [String] from a UTF-8 string slice.
    ///
    /// This copies the string data.
    pub fn from_str(agent: &mut Agent, str: &str, _gc: NoGcScope<'gc, '_>) -> Self {
        agent.heap.create(str)
    }

    /// Create a [String] from a [CodePoint].
    pub const fn from_code_point(cp: CodePoint) -> Self {
        // UTF-8 ranges and tags for encoding characters
        // Copied from 48d5fe9ec560b53b1f5069219b0d62015e1de5ba^:src/libcore/char.rs
        const TAG_CONT: u8 = 0b1000_0000;
        const TAG_TWO_B: u8 = 0b1100_0000;
        const TAG_THREE_B: u8 = 0b1110_0000;
        const TAG_FOUR_B: u8 = 0b1111_0000;
        const MAX_ONE_B: u32 = 0x80;
        const MAX_TWO_B: u32 = 0x800;
        const MAX_THREE_B: u32 = 0x10000;

        /// Adapted from 48d5fe9ec560b53b1f5069219b0d62015e1de5ba^:src/libcore/char.rs
        #[inline]
        const fn encode_utf8_raw(code: u32, dst: &mut [u8; 7]) {
            // Marked #[inline] to allow llvm optimizing it away
            if code < MAX_ONE_B {
                dst[0] = code as u8;
            } else if code < MAX_TWO_B {
                dst[0] = (code >> 6 & 0x1F) as u8 | TAG_TWO_B;
                dst[1] = (code & 0x3F) as u8 | TAG_CONT;
            } else if code < MAX_THREE_B {
                dst[0] = (code >> 12 & 0x0F) as u8 | TAG_THREE_B;
                dst[1] = (code >> 6 & 0x3F) as u8 | TAG_CONT;
                dst[2] = (code & 0x3F) as u8 | TAG_CONT;
            } else {
                dst[0] = (code >> 18 & 0x07) as u8 | TAG_FOUR_B;
                dst[1] = (code >> 12 & 0x3F) as u8 | TAG_CONT;
                dst[2] = (code >> 6 & 0x3F) as u8 | TAG_CONT;
                dst[3] = (code & 0x3F) as u8 | TAG_CONT;
            }
        }

        let mut s = SmallString::EMPTY;
        encode_utf8_raw(cp.to_u32(), s.data_mut());
        Self::SmallString(s)
    }

    pub(crate) fn from_str_direct(
        strings: &mut Vec<StringRecord>,
        string_lookup_table: &mut HashTable<HeapString<'static>>,
        string_hasher: &crate::hashing::TextHasher,
        alloc_counter: &mut usize,
        str: &str,
        gc: NoGcScope<'gc, '_>,
    ) -> Self {
        if let Ok(value) = String::try_from(str) {
            value.bind(gc)
        } else {
            let found =
                Self::find_equal_string_direct(strings, string_lookup_table, string_hasher, str);
            match found {
                Ok(string) => string,
                Err(hash) => {
                    let data = StringRecord::from_str(str, hash);
                    *alloc_counter += core::mem::size_of::<HeapString>();
                    String::String(Self::insert_string(
                        strings,
                        string_lookup_table,
                        string_hasher,
                        data,
                    ))
                    .bind(gc)
                }
            }
        }
    }

    /// ## Correctness
    ///
    /// The string must not exist in the string lookup table or strings vector;
    /// otherwise the table holds two equal strings and lookups may return
    /// either one.
    pub(crate) fn insert_string(
        strings: &mut Vec<StringRecord>,
        string_lookup_table: &mut HashTable<HeapString<'static>>,
        string_hasher: &crate::hashing::TextHasher,
        data: StringRecord,
    ) -> HeapString<'static> {
        let hash = data.table_hash(string_hasher);
        strings.push(data);
        let index = BaseIndex::last(strings);
        let s = HeapString(index);
        string_lookup_table.insert_unique(hash, s, |s| {
            strings[s.get_index()].table_hash(string_hasher)
        });
        s
    }

    /// Find existing heap String or return the value of the text.
    fn find_equal_string_direct(
        strings: &mut [StringRecord],
        string_lookup_table: &mut HashTable<HeapString<'static>>,
        string_hasher: &crate::hashing::TextHasher,
        message: &str,
    ) -> Result<String<'static>, u64> {
        debug_assert!(message.len() > 7);
        let message = Wtf8Str::from_str(message);
        let hash = string_hasher.text(message.as_bytes());
        string_lookup_table
            .find(string_hasher.table_hash(hash), |s| {
                let record = &strings[s.get_index()];
                record.len() == message.len() && record.text_is(message.as_bytes())
            })
            .map(|&s| s.into())
            .ok_or(hash)
    }

    /// Create a [String] from an owned Rust [`String`].
    ///
    /// This does not copy the string data.
    ///
    /// [`String`]: std::string::String
    pub fn from_string(
        agent: &mut Agent,
        string: std::string::String,
        gc: NoGcScope<'gc, '_>,
    ) -> Self {
        agent.heap.create(string).bind(gc)
    }

    /// Create a [String] from a WTF-8 buffer.
    pub fn from_wtf8_buf(agent: &mut Agent, string: Wtf8Buf, gc: NoGcScope<'gc, '_>) -> Self {
        agent.heap.create(string).bind(gc)
    }

    /// Create a [String] from a statically allocated UTF-8 string slice.
    ///
    /// This does not copy the string data.
    pub fn from_static_str(agent: &mut Agent, str: &'static str, _gc: NoGcScope<'gc, '_>) -> Self {
        if let Ok(value) = String::try_from(str) {
            value
        } else {
            agent.heap.alloc_static_str(str)
        }
    }
}

impl Scoped<'_, String<'static>> {
    /// Returns true if this is the empty string (`""`).
    pub fn is_empty_string(&self) -> bool {
        match self.inner {
            StringRootRepr::SmallString(s) => s.is_empty(),
            StringRootRepr::HeapRef(_) => false,
        }
    }

    /// Covert the heap-allocated String into UTF-8.
    pub fn to_string_lossy<'string, 'agent: 'string>(
        &'string self,
        agent: &'agent Agent,
    ) -> Cow<'string, str> {
        match &self.inner {
            StringRootRepr::SmallString(s) => s.to_string_lossy(),
            StringRootRepr::HeapRef(_) => {
                let String::String(s) = self.get(agent) else {
                    unreachable!();
                };
                s.to_string_lossy(agent)
            }
        }
    }
}

/// Bytes from which a concatenation is taken for a text that may be appended
/// to again ([`Heap::alloc_concatenation`]); shorter strings are cheap to
/// copy and hash whole.
const LONG_CONCATENATION: usize = 256;

impl<'a> CreateHeapData<StringRecord, String<'a>> for Heap {
    fn create(&mut self, data: StringRecord) -> String<'a> {
        let hash = data.table_hash(&self.string_hasher);
        self.alloc_counter += core::mem::size_of::<StringRecord>();
        self.data_bytes_since_gc += data.allocated_bytes();
        self.strings.push(data);
        let index = BaseIndex::last(&self.strings);
        let s = HeapString(index);
        self.alloc_counter += core::mem::size_of::<HeapString>();
        self.string_lookup_table.insert_unique(hash, s, |s| {
            self.strings[s.get_index()].table_hash(&self.string_hasher)
        });
        String::String(s)
    }
}

impl Heap {
    /// Allocates a heap string without entering it in the string lookup
    /// table, so that its text is never hashed: for text that no script gets
    /// as a value, such as the source text a SourceCode keeps.
    ///
    /// ## Correctness
    ///
    /// The string must never become a JavaScript value or a property key:
    /// heap strings are compared by index, and an equal string made later
    /// through the lookup table would be another one. The text must not fit
    /// a small string.
    pub(crate) fn alloc_unlisted_str(&mut self, text: &str) -> HeapString<'static> {
        let data = StringRecord::unlisted(text);
        self.alloc_counter += core::mem::size_of::<StringRecord>();
        self.data_bytes_since_gc += data.len();
        self.strings.push(data);
        self.alloc_counter += core::mem::size_of::<HeapString>();
        HeapString(BaseIndex::last(&self.strings))
    }
}

impl HeapMarkAndSweep for String<'static> {
    #[inline(always)]
    fn mark_values(&self, queues: &mut WorkQueues) {
        if let Self::String(idx) = self {
            idx.mark_values(queues);
        }
    }

    #[inline(always)]
    fn sweep_values(&mut self, compactions: &CompactionLists) {
        if let Self::String(idx) = self {
            idx.sweep_values(compactions);
        }
    }
}

impl HeapMarkAndSweep for HeapString<'static> {
    fn mark_values(&self, queues: &mut WorkQueues) {
        queues.strings.push(*self);
    }

    fn sweep_values(&mut self, compactions: &CompactionLists) {
        compactions.strings.shift_index(&mut self.0);
    }
}

impl HeapSweepWeakReference for HeapString<'static> {
    fn sweep_weak_reference(self, compactions: &CompactionLists) -> Option<Self> {
        compactions.strings.shift_weak_index(self.0).map(Self)
    }
}

impl Rootable for String<'_> {
    type RootRepr = StringRootRepr;

    #[inline]
    fn to_root_repr(value: Self) -> Result<Self::RootRepr, HeapRootData> {
        match value {
            Self::String(s) => Err(HeapRootData::from(s)),
            Self::SmallString(s) => Ok(Self::RootRepr::SmallString(s)),
        }
    }

    #[inline]
    fn from_root_repr(value: &Self::RootRepr) -> Result<Self, HeapRootRef> {
        match *value {
            Self::RootRepr::SmallString(s) => Ok(Self::SmallString(s)),
            Self::RootRepr::HeapRef(heap_root_ref) => Err(heap_root_ref),
        }
    }

    #[inline]
    fn from_heap_ref(heap_ref: HeapRootRef) -> Self::RootRepr {
        Self::RootRepr::HeapRef(heap_ref)
    }

    #[inline]
    fn from_heap_data(heap_data: HeapRootData) -> Option<Self> {
        match heap_data {
            HeapRootData::String(s) => Some(Self::String(s)),
            _ => None,
        }
    }
}
