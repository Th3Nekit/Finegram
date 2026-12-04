// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.

use crate::width::usize_from_i64;
use core::str::FromStr;
use small_string::SmallString;
use std::cmp::Ordering;
use unicode_normalization::{
    IsNormalized, UnicodeNormalization, is_nfc_quick, is_nfd_quick, is_nfkc_quick, is_nfkd_quick,
};
use wtf8::{CodePoint, Wtf8Buf, Wtf8Str};

use crate::ecmascript::{Object, get};
#[cfg(feature = "regexp")]
use crate::ecmascript::{get_object_method, invoke, reg_exp_create};
use crate::{
    ecmascript::{
        Agent, ArgumentsList, Array, BUILTIN_STRING_MEMORY, Behaviour, Builtin, BuiltinIntrinsic,
        ExceptionType, JsResult, Number, Primitive, PrimitiveObjectData, PrimitiveObjectRecord,
        PropertyKey, Realm, String, StringIterator, Value, builders::OrdinaryObjectBuilder,
        call_function, create_array_from_list, is_callable, is_reg_exp, is_trimmable_whitespace,
        require_object_coercible, to_integer_or_infinity, to_integer_or_infinity_number, to_length,
        to_number, to_string, to_string_primitive, to_uint32, try_result_into_js,
        try_to_integer_or_infinity, try_to_length, try_to_string,
    },
    engine::{Bindable, GcScope, NoGcScope, Scopable, Scoped},
    heap::{ArenaAccess, HeapIndexHandle, IntrinsicFunctionIndexes, WellKnownSymbols},
};

pub(crate) struct StringPrototype;

/// The longest text that a function run in place of its call makes without
/// asking whether it fits the heap limit, as a short concatenation does not
/// ask: the poll after it holds the heap to the limit.
const DIRECT_TEXT_BYTES: usize = 4096;

struct StringPrototypeGetAt;
impl Builtin for StringPrototypeGetAt {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.at;
    const LENGTH: u8 = 1;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::at);
}
struct StringPrototypeCharAt;
impl Builtin for StringPrototypeCharAt {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.charAt;
    const LENGTH: u8 = 1;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::char_at);
}
struct StringPrototypeCharCodeAt;
impl Builtin for StringPrototypeCharCodeAt {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.charCodeAt;
    const LENGTH: u8 = 1;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::char_code_at);
}
struct StringPrototypeCodePointAt;
impl Builtin for StringPrototypeCodePointAt {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.codePointAt;
    const LENGTH: u8 = 1;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::code_point_at);
}
struct StringPrototypeConcat;
impl Builtin for StringPrototypeConcat {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.concat;
    const LENGTH: u8 = 1;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::concat);
}
struct StringPrototypeEndsWith;
impl Builtin for StringPrototypeEndsWith {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.endsWith;
    const LENGTH: u8 = 1;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::ends_with);
}
struct StringPrototypeIncludes;
impl Builtin for StringPrototypeIncludes {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.includes;
    const LENGTH: u8 = 1;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::includes);
}
struct StringPrototypeIndexOf;
impl Builtin for StringPrototypeIndexOf {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.indexOf;
    const LENGTH: u8 = 1;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::index_of);
}
struct StringPrototypeIsWellFormed;
impl Builtin for StringPrototypeIsWellFormed {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.isWellFormed;
    const LENGTH: u8 = 0;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::is_well_formed);
}
struct StringPrototypeLastIndexOf;
impl Builtin for StringPrototypeLastIndexOf {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.lastIndexOf;
    const LENGTH: u8 = 1;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::last_index_of);
}
struct StringPrototypeLocaleCompare;
impl Builtin for StringPrototypeLocaleCompare {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.localeCompare;
    const LENGTH: u8 = 1;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::locale_compare);
}
#[cfg(feature = "regexp")]
struct StringPrototypeMatch;
#[cfg(feature = "regexp")]
impl Builtin for StringPrototypeMatch {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.r#match;
    const LENGTH: u8 = 1;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::r#match);
}
#[cfg(feature = "regexp")]
struct StringPrototypeMatchAll;
#[cfg(feature = "regexp")]
impl Builtin for StringPrototypeMatchAll {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.matchAll;
    const LENGTH: u8 = 1;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::match_all);
}
struct StringPrototypeNormalize;
impl Builtin for StringPrototypeNormalize {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.normalize;
    const LENGTH: u8 = 0;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::normalize);
}
struct StringPrototypePadEnd;
impl Builtin for StringPrototypePadEnd {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.padEnd;
    const LENGTH: u8 = 1;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::pad_end);
}
struct StringPrototypePadStart;
impl Builtin for StringPrototypePadStart {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.padStart;
    const LENGTH: u8 = 1;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::pad_start);
}
struct StringPrototypeRepeat;
impl Builtin for StringPrototypeRepeat {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.repeat;
    const LENGTH: u8 = 1;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::repeat);
}
struct StringPrototypeReplace;
impl Builtin for StringPrototypeReplace {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.replace;
    const LENGTH: u8 = 2;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::replace);
}
struct StringPrototypeReplaceAll;
impl Builtin for StringPrototypeReplaceAll {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.replaceAll;
    const LENGTH: u8 = 2;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::replace_all);
}
#[cfg(feature = "regexp")]
struct StringPrototypeSearch;
#[cfg(feature = "regexp")]
impl Builtin for StringPrototypeSearch {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.search;
    const LENGTH: u8 = 1;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::search);
}
struct StringPrototypeSlice;
impl Builtin for StringPrototypeSlice {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.slice;
    const LENGTH: u8 = 2;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::slice);
}
struct StringPrototypeSplit;
impl Builtin for StringPrototypeSplit {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.split;
    const LENGTH: u8 = 2;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::split);
}
struct StringPrototypeStartsWith;
impl Builtin for StringPrototypeStartsWith {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.startsWith;
    const LENGTH: u8 = 1;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::starts_with);
}
struct StringPrototypeSubstring;
impl Builtin for StringPrototypeSubstring {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.substring;
    const LENGTH: u8 = 1;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::substring);
}
struct StringPrototypeToLocaleLowerCase;
impl Builtin for StringPrototypeToLocaleLowerCase {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.toLocaleLowerCase;
    const LENGTH: u8 = 0;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::to_locale_lower_case);
}
struct StringPrototypeToLocaleUpperCase;
impl Builtin for StringPrototypeToLocaleUpperCase {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.toLocaleUpperCase;
    const LENGTH: u8 = 0;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::to_locale_upper_case);
}
struct StringPrototypeToLowerCase;
impl Builtin for StringPrototypeToLowerCase {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.toLowerCase;
    const LENGTH: u8 = 0;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::to_lower_case);
}
struct StringPrototypeToString;
impl Builtin for StringPrototypeToString {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.toString;
    const LENGTH: u8 = 0;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::value_of);
}
struct StringPrototypeToUpperCase;
impl Builtin for StringPrototypeToUpperCase {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.toUpperCase;
    const LENGTH: u8 = 0;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::to_upper_case);
}
struct StringPrototypeToWellFormed;
impl Builtin for StringPrototypeToWellFormed {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.toWellFormed;
    const LENGTH: u8 = 0;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::to_well_formed);
}
struct StringPrototypeTrim;
impl Builtin for StringPrototypeTrim {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.trim;
    const LENGTH: u8 = 0;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::trim);
}
struct StringPrototypeTrimEnd;
impl Builtin for StringPrototypeTrimEnd {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.trimEnd;
    const LENGTH: u8 = 0;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::trim_end);
}
impl BuiltinIntrinsic for StringPrototypeTrimEnd {
    const INDEX: IntrinsicFunctionIndexes = IntrinsicFunctionIndexes::StringPrototypeTrimEnd;
}
struct StringPrototypeTrimStart;
impl Builtin for StringPrototypeTrimStart {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.trimStart;
    const LENGTH: u8 = 0;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::trim_start);
}
impl BuiltinIntrinsic for StringPrototypeTrimStart {
    const INDEX: IntrinsicFunctionIndexes = IntrinsicFunctionIndexes::StringPrototypeTrimStart;
}
struct StringPrototypeValueOf;
impl Builtin for StringPrototypeValueOf {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.valueOf;
    const LENGTH: u8 = 0;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::value_of);
}
struct StringPrototypeIterator;
impl Builtin for StringPrototypeIterator {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY._Symbol_iterator_;
    const KEY: Option<PropertyKey<'static>> = Some(WellKnownSymbols::Iterator.to_property_key());
    const LENGTH: u8 = 0;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::iterator);
}

#[cfg(feature = "annex-b-string")]
struct StringPrototypeSubstr;
#[cfg(feature = "annex-b-string")]
impl Builtin for StringPrototypeSubstr {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.substr;
    const LENGTH: u8 = 2;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::substr);
}

#[cfg(feature = "annex-b-string")]
struct StringPrototypeAnchor;
#[cfg(feature = "annex-b-string")]
impl Builtin for StringPrototypeAnchor {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.anchor;
    const LENGTH: u8 = 1;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::anchor);
}

#[cfg(feature = "annex-b-string")]
struct StringPrototypeBig;
#[cfg(feature = "annex-b-string")]
impl Builtin for StringPrototypeBig {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.big;
    const LENGTH: u8 = 0;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::big);
}

#[cfg(feature = "annex-b-string")]
struct StringPrototypeBlink;
#[cfg(feature = "annex-b-string")]
impl Builtin for StringPrototypeBlink {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.blink;
    const LENGTH: u8 = 0;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::blink);
}

#[cfg(feature = "annex-b-string")]
struct StringPrototypeBold;
#[cfg(feature = "annex-b-string")]
impl Builtin for StringPrototypeBold {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.bold;
    const LENGTH: u8 = 0;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::bold);
}

#[cfg(feature = "annex-b-string")]
struct StringPrototypeFixed;
#[cfg(feature = "annex-b-string")]
impl Builtin for StringPrototypeFixed {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.fixed;
    const LENGTH: u8 = 0;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::fixed);
}

#[cfg(feature = "annex-b-string")]
struct StringPrototypeFontcolor;
#[cfg(feature = "annex-b-string")]
impl Builtin for StringPrototypeFontcolor {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.fontcolor;
    const LENGTH: u8 = 1;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::fontcolor);
}

#[cfg(feature = "annex-b-string")]
struct StringPrototypeFontsize;
#[cfg(feature = "annex-b-string")]
impl Builtin for StringPrototypeFontsize {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.fontsize;
    const LENGTH: u8 = 1;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::fontsize);
}

#[cfg(feature = "annex-b-string")]
struct StringPrototypeItalics;
#[cfg(feature = "annex-b-string")]
impl Builtin for StringPrototypeItalics {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.italics;
    const LENGTH: u8 = 0;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::italics);
}

#[cfg(feature = "annex-b-string")]
struct StringPrototypeLink;
#[cfg(feature = "annex-b-string")]
impl Builtin for StringPrototypeLink {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.link;
    const LENGTH: u8 = 1;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::link);
}

#[cfg(feature = "annex-b-string")]
struct StringPrototypeSmall;
#[cfg(feature = "annex-b-string")]
impl Builtin for StringPrototypeSmall {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.small;
    const LENGTH: u8 = 0;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::small);
}

#[cfg(feature = "annex-b-string")]
struct StringPrototypeStrike;
#[cfg(feature = "annex-b-string")]
impl Builtin for StringPrototypeStrike {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.strike;
    const LENGTH: u8 = 0;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::strike);
}

#[cfg(feature = "annex-b-string")]
struct StringPrototypeSub;
#[cfg(feature = "annex-b-string")]
impl Builtin for StringPrototypeSub {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.sub;
    const LENGTH: u8 = 0;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::sub);
}

#[cfg(feature = "annex-b-string")]
struct StringPrototypeSup;
#[cfg(feature = "annex-b-string")]
impl Builtin for StringPrototypeSup {
    const NAME: String<'static> = BUILTIN_STRING_MEMORY.sup;
    const LENGTH: u8 = 0;
    const BEHAVIOUR: Behaviour = Behaviour::Regular(StringPrototype::sup);
}

impl StringPrototype {
    /// ### [22.1.3.1 String.prototype.at ( index )](https://tc39.es/ecma262/#sec-string.prototype.at)
    fn at<'gc>(
        agent: &mut Agent,
        this_value: Value,
        args: ArgumentsList,
        mut gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        let nogc = gc.nogc();
        let this_value = this_value.bind(nogc);
        let index = args.get(0).bind(nogc);
        let (s, relative_index) = if let (Ok(s), Value::Integer(relative_index)) =
            (String::try_from(this_value), index)
        {
            (s, relative_index.into_i64())
        } else {
            let index = index.scope(agent, nogc);
            // 1. Let O be ? RequireObjectCoercible(this value).
            let o = require_object_coercible(agent, this_value, nogc)
                .unbind()?
                .bind(nogc);
            // 2. Let S be ? ToString(O).
            let s = to_string(agent, o.unbind(), gc.reborrow())
                .unbind()?
                .scope(agent, gc.nogc());
            // 4. Let relativeIndex be ? ToIntegerOrInfinity(pos).
            let relative_index = to_integer_or_infinity(agent, index.get(agent), gc.reborrow())
                .unbind()?
                .into_i64();
            (s.get(agent).bind(gc.nogc()), relative_index)
        };
        // 3. Let len be the length of S.
        let len = i64::try_from(s.utf16_len_(agent)).unwrap();
        // 5. If relativeIndex ≥ 0, then
        let k = if relative_index >= 0 {
            // a. Let k be relativeIndex.
            relative_index
        } else {
            // 6. Else,
            //   a. Let k be len + relativeIndex.
            len + relative_index
        };
        // 7. If k < 0 or k ≥ len, return undefined.
        if k < 0 || k >= len {
            Ok(Value::Undefined)
        } else {
            // 8. Return the substring of S from k to k + 1.
            let ch = s.char_code_at_(agent, usize::try_from(k).unwrap());
            Ok(SmallString::from_code_point(ch).into())
        }
    }

    /// ### [22.1.3.2 String.prototype.charAt ( pos )](https://tc39.es/ecma262/#sec-string.prototype.charat)
    fn char_at<'gc>(
        agent: &mut Agent,
        this_value: Value,
        args: ArgumentsList,
        mut gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        let nogc = gc.nogc();
        let this_value = this_value.bind(nogc);
        let pos = args.get(0).bind(nogc);
        let (s, position) =
            if let (Ok(s), Value::Integer(position)) = (String::try_from(this_value), pos) {
                (s, position.into_i64())
            } else {
                let pos = pos.scope(agent, nogc);
                // 1. Let O be ? RequireObjectCoercible(this value).
                let o = require_object_coercible(agent, this_value, nogc)
                    .unbind()?
                    .bind(nogc);
                // 2. Let S be ? ToString(O).
                let s = to_string(agent, o.unbind(), gc.reborrow())
                    .unbind()?
                    .scope(agent, gc.nogc());
                // 3. Let position be ? ToIntegerOrInfinity(pos).
                let position = to_integer_or_infinity(agent, pos.get(agent), gc.reborrow())
                    .unbind()?
                    .into_i64();
                (s.get(agent).bind(gc.nogc()), position)
            };
        let s = s.unbind();
        let gc = gc.into_nogc();
        Ok(Self::char_at_of(agent, s.bind(gc), position, gc))
    }

    /// String.prototype.charAt of a String and an integral position.
    pub(crate) fn char_at_of<'gc>(
        agent: &mut Agent,
        s: String<'gc>,
        position: i64,
        _: NoGcScope<'gc, '_>,
    ) -> Value<'gc> {
        // 4. Let size be the length of S.
        let size = s.utf16_len_(agent);
        // 5. If position < 0 or position ≥ size, return the empty String.
        if position < 0 || position >= i64::try_from(size).unwrap() {
            String::EMPTY_STRING.into()
        } else {
            // 6. Return the substring of S from position to position + 1.
            let ch = s.char_code_at_(agent, usize::try_from(position).unwrap());
            SmallString::from_code_point(ch).into()
        }
    }

    /// ### [22.1.3.3 String.prototype.charCodeAt ( pos )](https://tc39.es/ecma262/#sec-string.prototype.charcodeat)
    fn char_code_at<'gc>(
        agent: &mut Agent,
        this_value: Value,
        args: ArgumentsList,
        mut gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        let nogc = gc.nogc();
        let this_value = this_value.bind(nogc);
        let pos = args.get(0).bind(nogc);
        let (s, position) =
            if let (Ok(s), Value::Integer(position)) = (String::try_from(this_value), pos) {
                (s, position.into_i64())
            } else {
                let pos = pos.scope(agent, nogc);
                // 1. Let O be ? RequireObjectCoercible(this value).
                let o = require_object_coercible(agent, this_value, nogc)
                    .unbind()?
                    .bind(nogc);
                // 2. Let S be ? ToString(O).
                let s = to_string(agent, o.unbind(), gc.reborrow())
                    .unbind()?
                    .scope(agent, gc.nogc());
                // 3. Let position be ? ToIntegerOrInfinity(pos).
                let position = to_integer_or_infinity(agent, pos.get(agent), gc.reborrow())
                    .unbind()?
                    .into_i64();
                (s.get(agent).bind(gc.nogc()), position)
            };
        let s = s.unbind();
        let gc = gc.into_nogc();
        Ok(Self::char_code_at_of(agent, s.bind(gc), position, gc))
    }

    /// String.prototype.charCodeAt of a String and an integral position.
    pub(crate) fn char_code_at_of<'gc>(
        agent: &mut Agent,
        s: String<'gc>,
        position: i64,
        _: NoGcScope<'gc, '_>,
    ) -> Value<'gc> {
        // 4. Let size be the length of S.
        let size = s.utf16_len_(agent);
        // 5. If position < 0 or position ≥ size, return NaN.
        if position < 0 || position >= i64::try_from(size).unwrap() {
            Value::nan()
        } else {
            // 6. Return the Number value for the numeric value of the code unit at index position
            // within the String S.
            let ch = s.char_code_at_(agent, usize::try_from(position).unwrap());
            Value::from(ch.to_u32())
        }
    }

    /// Which of the functions of %String.prototype% the interpreter may run
    /// in place: those that only compute from a String, Strings and
    /// integers.
    pub(crate) fn direct_builtin(
        function: crate::ecmascript::RegularFn,
    ) -> Option<crate::ecmascript::DirectBuiltin> {
        use crate::ecmascript::{DirectBuiltin, RegularFn};
        let functions: [(RegularFn, DirectBuiltin); 11] = [
            (Self::repeat, DirectBuiltin::StringRepeat),
            (Self::pad_start, DirectBuiltin::StringPadStart),
            (Self::pad_end, DirectBuiltin::StringPadEnd),
            (Self::char_code_at, DirectBuiltin::StringCharCodeAt),
            (Self::char_at, DirectBuiltin::StringCharAt),
            (Self::slice, DirectBuiltin::StringSlice),
            (Self::substring, DirectBuiltin::StringSubstring),
            (Self::starts_with, DirectBuiltin::StringStartsWith),
            (Self::ends_with, DirectBuiltin::StringEndsWith),
            (Self::index_of, DirectBuiltin::StringIndexOf),
            (Self::includes, DirectBuiltin::StringIncludes),
        ];
        functions
            .into_iter()
            .find(|(candidate, _)| core::ptr::fn_addr_eq(*candidate, function))
            .map(|(_, direct)| direct)
    }

    /// The result of the function `direct` names for the String `s` and
    /// `arguments`, where it takes them as they are (integers for
    /// positions, a String to look for): what a call of the function returns
    /// for them, with nothing else done. None for any other arguments.
    #[inline]
    pub(crate) fn run_direct<'gc>(
        agent: &mut Agent,
        direct: crate::ecmascript::DirectBuiltin,
        s: String<'gc>,
        arguments: &[Value<'gc>],
        gc: NoGcScope<'gc, '_>,
    ) -> Option<Value<'gc>> {
        use crate::ecmascript::DirectBuiltin;
        match direct {
            DirectBuiltin::StringCharCodeAt | DirectBuiltin::StringCharAt => {
                let Some(&Value::Integer(position)) = arguments.first() else {
                    return None;
                };
                let position = position.into_i64();
                Some(if direct == DirectBuiltin::StringCharAt {
                    Self::char_at_of(agent, s, position, gc)
                } else {
                    Self::char_code_at_of(agent, s, position, gc)
                })
            }
            DirectBuiltin::StringSlice | DirectBuiltin::StringSubstring => {
                let Some(&Value::Integer(start)) = arguments.first() else {
                    return None;
                };
                let end = match arguments.get(1) {
                    None | Some(Value::Undefined) => None,
                    Some(Value::Integer(end)) => Some(end.into_i64()),
                    _ => return None,
                };
                let start = start.into_i64();
                Some(if direct == DirectBuiltin::StringSlice {
                    Self::slice_of(agent, s, start, end, gc).into()
                } else {
                    Self::substring_of(agent, s, start, end, gc).into()
                })
            }
            // A short text made of copies of a String: a longer one is
            // asked for where the call can refuse it.
            DirectBuiltin::StringRepeat => {
                let Some(&Value::Integer(count)) = arguments.first() else {
                    return None;
                };
                let count = usize::try_from(count.into_i64()).ok()?;
                if count == 0 || s.is_empty_string() {
                    return Some(String::EMPTY_STRING.into());
                }
                if count == 1 {
                    return Some(s.into());
                }
                if s.len_(agent).saturating_mul(count) > DIRECT_TEXT_BYTES {
                    return None;
                }
                Some(Self::repeat_of(agent, s, count, gc).into())
            }
            DirectBuiltin::StringPadStart | DirectBuiltin::StringPadEnd => {
                let Some(&Value::Integer(max_length)) = arguments.first() else {
                    return None;
                };
                let fill_string = match arguments.get(1) {
                    None | Some(Value::Undefined) => BUILTIN_STRING_MEMORY.r#__,
                    Some(&fill_string) => String::try_from(fill_string).ok()?,
                };
                let max_length = max_length.into_i64();
                if max_length > DIRECT_TEXT_BYTES as i64 / 4
                    || fill_string.len_(agent) > DIRECT_TEXT_BYTES / 4
                {
                    return None;
                }
                let placement_start = direct == DirectBuiltin::StringPadStart;
                // Refused at the heap limit: the call says so.
                string_pad(agent, s, max_length, fill_string, placement_start, gc).ok()
            }
            DirectBuiltin::StringStartsWith
            | DirectBuiltin::StringEndsWith
            | DirectBuiltin::StringIndexOf
            | DirectBuiltin::StringIncludes => {
                let search = String::try_from(*arguments.first()?).ok()?;
                let position = match arguments.get(1) {
                    None | Some(Value::Undefined) => None,
                    Some(Value::Integer(position)) => {
                        Some(usize_from_i64(position.into_i64().max(0)))
                    }
                    _ => return None,
                };
                Some(match direct {
                    DirectBuiltin::StringStartsWith => {
                        Self::starts_with_at(agent, s, search, position.unwrap_or(0)).into()
                    }
                    DirectBuiltin::StringEndsWith => {
                        Self::ends_with_at(agent, s, search, position.unwrap_or(usize::MAX)).into()
                    }
                    DirectBuiltin::StringIndexOf => {
                        Self::index_of_from(agent, s, search, position.unwrap_or(0))
                    }
                    _ => Self::includes_from(agent, s, search, position.unwrap_or(0)).into(),
                })
            }
            _ => None,
        }
    }

    /// String.prototype.startsWith of two Strings and a start that is not
    /// negative.
    fn starts_with_at(agent: &Agent, s: String, search_str: String, start: usize) -> bool {
        // 9. Let searchLength be the length of searchStr.
        // 10. If searchLength = 0, return true.
        if search_str.len_(agent) == 0 {
            return true;
        }
        // 11. Let end be start + searchLength.
        // 12. If end > len, return false.
        // 13. Let substring be the substring of S from start to end.
        // 14. If substring is searchStr, return true.
        // 15. Return false.
        s.has_substring_at_(agent, search_str, start)
    }

    /// String.prototype.endsWith of two Strings and an end position that is
    /// not negative (`usize::MAX` for none).
    fn ends_with_at(agent: &Agent, s: String, search_str: String, pos: usize) -> bool {
        // 6. Let len be the length of S.
        // 8. Let end be the result of clamping pos between 0 and len.
        let end = pos.min(s.utf16_len_(agent));
        // 9. Let searchLength be the length of searchStr.
        let search_length = search_str.utf16_len_(agent);
        // 10. If searchLength = 0, return true.
        // 11. Let start be end - searchLength.
        // 12. If start < 0, return false.
        let Some(start) = end.checked_sub(search_length) else {
            return false;
        };
        // 13. Let substring be the substring of S from start to end.
        // 14. If substring is searchStr, return true.
        // 15. Return false.
        s.has_substring_at_(agent, search_str, start)
    }

    /// String.prototype.includes of two Strings and a position that is not
    /// negative.
    fn includes_from(agent: &Agent, s: String, search_str: String, pos: usize) -> bool {
        // 8. Let len be the length of S.
        // 9. Let start be the result of clamping pos between 0 and len.
        let start = pos.min(s.utf16_len_(agent));
        // 10. Let index be StringIndexOf(S, searchStr, start).
        // 11. If index is not-found, return false.
        // 12. Return true.
        s.index_of_(agent, search_str, start).is_some()
    }

    /// String.prototype.indexOf of two Strings and a position that is not
    /// negative.
    fn index_of_from<'gc>(agent: &Agent, s: String, search_str: String, pos: usize) -> Value<'gc> {
        // 6. Let len be the length of S.
        // 7. Let start be the result of clamping pos between 0 and len.
        let start = pos.min(s.utf16_len_(agent));
        // 8. Let result be StringIndexOf(S, searchStr, start).
        // 9. If result is not-found, return -1𝔽.
        // 10. Return 𝔽(result).
        if let Some(result) = s.index_of_(agent, search_str, start) {
            Number::try_from(result).unwrap().into()
        } else {
            Number::from(-1).into()
        }
    }

    /// String.prototype.slice of a String and integral positions.
    fn slice_of<'gc>(
        agent: &mut Agent,
        s: String<'gc>,
        start: i64,
        end: Option<i64>,
        gc: NoGcScope<'gc, '_>,
    ) -> String<'gc> {
        // 3. Let len be the length of S.
        let len = i64::try_from(s.utf16_len_(agent)).unwrap();
        // 6. Else if intStart < 0, let from be max(len + intStart, 0).
        // 7. Else, let from be min(intStart, len).
        let from = if start < 0 {
            len.saturating_add(start).max(0)
        } else {
            start.min(len)
        };
        // 8. If end is undefined, let intEnd be len.
        // 10. Else if intEnd < 0, let to be max(len + intEnd, 0).
        // 11. Else, let to be min(intEnd, len).
        let to = match end {
            None => len,
            Some(end) if end < 0 => len.saturating_add(end).max(0),
            Some(end) => end.min(len),
        };
        // 12. If from ≥ to, return the empty String.
        // 13. Return the substring of S from from to to.
        s.utf16_substring(agent, usize_from_i64(from), usize_from_i64(to), gc)
    }

    /// String.prototype.substring of a String and integral positions.
    fn substring_of<'gc>(
        agent: &mut Agent,
        s: String<'gc>,
        start: i64,
        end: Option<i64>,
        gc: NoGcScope<'gc, '_>,
    ) -> String<'gc> {
        // Fast path: can we return `s` without computing the UTF-16 length?
        // We can if int_start <= 0 and we know int_end must be >= len
        // (i.e. it's either None or is greater than the UTF-8 length).
        if start <= 0 && end.is_none_or(|end| end >= s.len_(agent) as i64) {
            return s;
        }
        let len = s.utf16_len_(agent);
        // 6. Let finalStart be the result of clamping intStart between 0 and len.
        let final_start = usize_from_i64(start.max(0)).min(len);
        // 7. Let finalEnd be the result of clamping intEnd between 0 and len.
        let final_end = end.map_or(len, |end| usize_from_i64(end.max(0)).min(len));
        // 8. Let from be min(finalStart, finalEnd)
        let from = final_start.min(final_end);
        // 9. Let to be max(finalStart, finalEnd).
        let to = final_start.max(final_end);
        // 10. Return the substring of S from from to to.
        s.utf16_substring(agent, from, to, gc)
    }

    /// ### [22.1.3.4 String.prototype.codePointAt ( pos )](https://tc39.es/ecma262/#sec-string.prototype.codepointat)
    ///
    /// > NOTE 1: This method returns a non-negative integral Number less than
    /// > or equal to 0x10FFFF𝔽 that is the numeric value of the UTF-16 encoded
    /// > code point (6.1.4) starting at the string element at index pos within
    /// > the String resulting from converting this object to a String. If
    /// > there is no element at that index, the result is undefined. If a
    /// > valid UTF-16 surrogate pair does not begin at pos, the result is the
    /// > code unit at pos.
    ///
    /// > NOTE 2: This method is intentionally generic; it does not require
    /// > that its this value be a String object. Therefore it can be
    /// > transferred to other kinds of objects for use as a method.
    fn code_point_at<'gc>(
        agent: &mut Agent,
        this_value: Value,
        args: ArgumentsList,
        mut gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        let nogc = gc.nogc();
        let this_value = this_value.bind(nogc);
        let pos = args.get(0).bind(nogc);
        let (s, position) =
            if let (Ok(s), Value::Integer(position)) = (String::try_from(this_value), pos) {
                (s, position.into_i64())
            } else {
                let pos = pos.scope(agent, nogc);
                // 1. Let O be ? RequireObjectCoercible(this value).
                let o = require_object_coercible(agent, this_value, nogc)
                    .unbind()?
                    .bind(nogc);
                // 2. Let S be ? ToString(O).
                let s = to_string(agent, o.unbind(), gc.reborrow())
                    .unbind()?
                    .scope(agent, gc.nogc());
                // 3. Let position be ? ToIntegerOrInfinity(pos).
                let position = to_integer_or_infinity(agent, pos.get(agent), gc.reborrow())
                    .unbind()?
                    .into_i64();
                (s.get(agent).bind(gc.nogc()), position)
            };
        // 4. Let size be the length of S.
        let size = s.utf16_len_(agent);
        // 5. If position < 0 or position ≥ size, return undefined.
        if position < 0 || position >= i64::try_from(size).unwrap() {
            Ok(Value::Undefined)
        } else {
            // 6. Let cp be CodePointAt(S, position).
            let cp = s.code_point_at_(agent, usize_from_i64(position));
            // 7. Return 𝔽(cp.[[CodePoint]]).
            Ok(Value::from(cp.to_u32()))
        }
    }

    /// ### [22.1.3.5 String.prototype.concat ( ...args )](https://tc39.es/ecma262/#sec-string.prototype.concat)
    ///
    /// > NOTE 1: When this method is called it returns the String value
    /// > consisting of the code units of the this value (converted to a
    /// > String) followed by the code units of each of the arguments converted
    /// > to a String. The result is a String value, not a String object.
    ///
    /// > NOTE 2: This method is intentionally generic; it does not require
    /// > that its this value be a String object. Therefore it can be
    /// > transferred to other kinds of objects for use as a method.
    fn concat<'gc>(
        agent: &mut Agent,
        this_value: Value,
        args: ArgumentsList,
        mut gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        let nogc = gc.nogc();
        let (s, args) = if let Ok(s) = String::try_from(this_value) {
            (s, &args[..])
        } else {
            // 1. Let O be ? RequireObjectCoercible(this value).
            let o = require_object_coercible(agent, this_value, nogc)
                .unbind()?
                .bind(nogc);
            if let Some(s) = try_result_into_js(try_to_string(agent, o, nogc))
                .unbind()?
                .bind(gc.nogc())
            {
                (s, &args[..])
            } else {
                let scoped_args = args
                    .iter()
                    .map(|arg| arg.scope(agent, nogc))
                    .collect::<Vec<_>>();
                // 2. Let S be ? ToString(O).
                let s = to_string(agent, o.unbind(), gc.reborrow())
                    .unbind()?
                    .scope(agent, gc.nogc());
                let mut scoped_string_args = scoped_args
                    .into_iter()
                    .map(|arg| {
                        let stack_arg = arg.get(agent);
                        let stack_arg = to_string(agent, stack_arg, gc.reborrow())
                            .unbind()?
                            .bind(gc.nogc());
                        Ok(arg.replace_self(agent, stack_arg.unbind()))
                    })
                    .collect::<JsResult<Vec<_>>>()?;
                scoped_string_args.insert(0, s);
                let nogc = gc.into_nogc();
                let string_args = scoped_string_args
                    .into_iter()
                    .map(|arg| arg.get(agent).bind(nogc))
                    .collect::<Vec<_>>();
                agent.check_concat_lengths(&string_args, nogc)?;
                return Ok(String::concat(agent, &string_args, nogc).into());
            }
        };
        // 3. Let R be S.
        let (strings, nogc) = if args.iter().all(|arg| arg.is_primitive()) {
            let mut strings = Vec::with_capacity(args.len() + 1);
            let s = s.unbind();
            let nogc = gc.into_nogc();
            strings.push(s.bind(nogc));
            for next in args.iter() {
                strings.push(
                    to_string_primitive(agent, Primitive::try_from(*next).unwrap(), nogc)
                        .unbind()?
                        .bind(nogc),
                );
            }
            (strings, nogc)
        } else {
            let scoped_args = args
                .iter()
                .map(|arg| arg.scope(agent, gc.nogc()))
                .collect::<Vec<_>>();
            let mut string_roots = Vec::with_capacity(args.len() + 1);
            string_roots.push(s.scope(agent, gc.nogc()));
            for next in scoped_args {
                let next_string = to_string(agent, next.get(agent), gc.reborrow())
                    .unbind()?
                    .bind(gc.nogc());
                string_roots.push(next.replace_self(agent, next_string.unbind()));
            }
            let nogc = gc.into_nogc();
            let strings = string_roots
                .into_iter()
                .map(|string_root| string_root.get(agent).bind(nogc))
                .collect::<Vec<_>>();
            (strings, nogc)
        };
        // 4. For each element next of args, do
        //     a. Let nextString be ? ToString(next).
        //     b. Set R to the string-concatenation of R and nextString.
        // 5. Return R.
        agent.check_concat_lengths(&strings, nogc)?;
        Ok(String::concat(agent, &strings, nogc).into())
    }

    /// ### [22.1.3.7 String.prototype.endsWith ( searchString \[ , endPosition \] )](https://tc39.es/ecma262/#sec-string.prototype.endswith)
    ///
    /// > NOTE 1: This method returns true if the sequence of code units of
    /// > searchString converted to a String is the same as the corresponding
    /// > code units of this object (converted to a String) starting at
    /// > `endPosition - length(this)`. Otherwise it returns false.
    ///
    /// > NOTE 2: Throwing an exception if the first argument is a RegExp is
    /// > specified in order to allow future editions to define extensions that
    /// > allow such argument values.
    ///
    /// > NOTE 3: This method is intentionally generic; it does not require
    /// > that its this value be a String object. Therefore it can be
    /// > transferred to other kinds of objects for use as a method.
    fn ends_with<'gc>(
        agent: &mut Agent,
        this_value: Value,
        args: ArgumentsList,
        mut gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        let nogc = gc.nogc();
        let this_value = this_value.bind(nogc);
        let search_string = args.get(0).bind(nogc);
        let end_position = args.get(1).bind(nogc);

        let (s, search_str, pos) = if let (Ok(s), Ok(search_str), Value::Undefined) = (
            String::try_from(this_value),
            String::try_from(search_string),
            end_position,
        ) {
            (s, search_str, usize::MAX)
        } else if let (Ok(s), Ok(search_str), Value::Integer(position)) = (
            String::try_from(this_value),
            String::try_from(search_string),
            end_position,
        ) {
            (s, search_str, usize_from_i64(position.into_i64().max(0)))
        } else {
            let search_string = search_string.scope(agent, nogc);
            let end_position = end_position.scope(agent, nogc);
            // 1. Let O be ? RequireObjectCoercible(this value).
            let o = require_object_coercible(agent, this_value, gc.nogc())
                .unbind()?
                .bind(gc.nogc());
            // 2. Let S be ? ToString(O).
            let s = to_string(agent, o.unbind(), gc.reborrow())
                .unbind()?
                .scope(agent, gc.nogc());

            // 3. Let isRegExp be ? IsRegExp(searchString).
            // 4. If isRegExp is true, throw a TypeError exception.
            if is_reg_exp(agent, search_string.get(agent), gc.reborrow()).unbind()? {
                return Err(agent.throw_exception_with_static_message(
                    ExceptionType::TypeError,
                    "searchString is RegExp",
                    gc.into_nogc(),
                ));
            }

            // 5. Let searchStr be ? ToString(searchString).
            let search_str = to_string(agent, search_string.get(agent), gc.reborrow())
                .unbind()?
                .bind(gc.nogc());
            let search_str = search_string.replace_self(agent, search_str.unbind());

            // 6. Let len be the length of S.
            // 7. If endPosition is undefined, let pos be len;
            let end_position = end_position.get(agent);
            let pos = if end_position.is_undefined() {
                usize::MAX
            } else {
                // else let pos be ? ToIntegerOrInfinity(endPosition).
                usize_from_i64(
                    to_integer_or_infinity(agent, end_position, gc.reborrow())
                        .unbind()?
                        .bind(gc.nogc())
                        .into_i64()
                        .max(0),
                )
            };

            let nogc = gc.nogc();
            (
                s.get(agent).bind(nogc),
                search_str.get(agent).bind(nogc),
                pos,
            )
        };

        Ok(Value::from(Self::ends_with_at(agent, s, search_str, pos)))
    }

    /// ### [22.1.3.8 String.prototype.includes ( searchString \[ , position \] )](https://tc39.es/ecma262/#sec-string.prototype.includes)
    ///
    /// > NOTE 1: If searchString appears as a substring of the result of
    /// > converting this object to a String, at one or more indices that are
    /// > greater than or equal to position, this function returns true;
    /// > otherwise, it returns false. If position is undefined, 0 is assumed,
    /// > so as to search all of the String.
    ///
    /// > NOTE 2: Throwing an exception if the first argument is a RegExp is
    /// > specified in order to allow future editions to define extensions that
    /// > allow such argument values.
    ///
    /// > NOTE 3: This method is intentionally generic; it does not require
    /// > that its this value be a String object. Therefore it can be
    /// > transferred to other kinds of objects for use as a method.
    fn includes<'gc>(
        agent: &mut Agent,
        this_value: Value,
        args: ArgumentsList,
        mut gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        let nogc = gc.nogc();
        let this_value = this_value.bind(nogc);
        let search_string = args.get(0).bind(nogc);
        let position = args.get(1).bind(nogc);

        let (s, search_str, pos) = if let (Ok(s), Ok(search_str), Value::Undefined) = (
            String::try_from(this_value),
            String::try_from(search_string),
            position,
        ) {
            (s, search_str, 0usize)
        } else if let (Ok(s), Ok(search_str), Value::Integer(position)) = (
            String::try_from(this_value),
            String::try_from(search_string),
            position,
        ) {
            (s, search_str, usize_from_i64(position.into_i64().max(0)))
        } else {
            let position = position.scope(agent, nogc);
            let search_string = search_string.scope(agent, nogc);
            // 1. Let O be ? RequireObjectCoercible(this value).
            let o = require_object_coercible(agent, this_value, gc.nogc())
                .unbind()?
                .bind(gc.nogc());
            // 2. Let S be ? ToString(O).
            let s = to_string(agent, o.unbind(), gc.reborrow())
                .unbind()?
                .scope(agent, gc.nogc());

            // 3. Let isRegExp be ? IsRegExp(searchString).
            // 4. If isRegExp is true, throw a TypeError exception.
            if is_reg_exp(agent, search_string.get(agent), gc.reborrow()).unbind()? {
                return Err(agent.throw_exception_with_static_message(
                    ExceptionType::TypeError,
                    "searchString is RegExp",
                    gc.into_nogc(),
                ));
            }

            // 5. Let searchStr be ? ToString(searchString).
            let search_str = to_string(agent, search_string.get(agent), gc.reborrow())
                .unbind()?
                .bind(gc.nogc());

            let search_str = search_string.replace_self(agent, search_str.unbind());
            // 6. Let pos be ? ToIntegerOrInfinity(position).
            let position = position.get(agent);
            let position_is_undefined = position.is_undefined();
            let pos = usize_from_i64(
                to_integer_or_infinity(agent, position, gc.reborrow())
                    .unbind()?
                    .bind(gc.nogc())
                    .into_i64()
                    .max(0),
            );
            // 7. Assert: If position is undefined, then pos is 0.
            assert!(!position_is_undefined || pos == 0);

            let nogc = gc.nogc();
            (
                s.get(agent).bind(nogc),
                search_str.get(agent).bind(nogc),
                pos,
            )
        };

        let search_str = search_str.bind(gc.nogc());

        Ok(Value::from(Self::includes_from(agent, s, search_str, pos)))
    }

    /// ### [22.1.3.9 String.prototype.indexOf ( searchString \[ , position \] )](https://tc39.es/ecma262/#sec-string.prototype.indexof)
    ///
    /// > NOTE 1: If searchString appears as a substring of the result of
    /// > converting this object to a String, at one or more indices that are
    /// > greater than or equal to position, then the smallest such index is
    /// > returned; otherwise, -1𝔽 is returned. If position is undefined, +0𝔽
    /// > is assumed, so as to search all of the String.
    ///
    /// > NOTE 2: This method is intentionally generic; it does not require
    /// > that its this value be a String object. Therefore it can be
    /// > transferred to other kinds of objects for use as a method.
    fn index_of<'gc>(
        agent: &mut Agent,
        this_value: Value,
        args: ArgumentsList,
        mut gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        let nogc = gc.nogc();
        let this_value = this_value.bind(nogc);
        let search_string = args.get(0).bind(nogc);
        let position = args.get(1).bind(nogc);

        let (s, search_str, pos) = if let (Ok(s), Ok(search_str), Value::Undefined) = (
            String::try_from(this_value),
            String::try_from(search_string),
            position,
        ) {
            (s, search_str, 0usize)
        } else if let (Ok(s), Ok(search_str), Value::Integer(position)) = (
            String::try_from(this_value),
            String::try_from(search_string),
            position,
        ) {
            (s, search_str, usize_from_i64(position.into_i64().max(0)))
        } else {
            let search_string = search_string.scope(agent, nogc);
            let position = position.scope(agent, nogc);
            // 1. Let O be ? RequireObjectCoercible(this value).
            let o = require_object_coercible(agent, this_value, nogc)
                .unbind()?
                .bind(nogc);
            // 2. Let S be ? ToString(O).
            let s = to_string(agent, o.unbind(), gc.reborrow())
                .unbind()?
                .scope(agent, gc.nogc());
            // 3. Let searchStr be ? ToString(searchString).
            let search_str = to_string(agent, search_string.get(agent), gc.reborrow())
                .unbind()?
                .bind(gc.nogc());
            let search_str = search_string.replace_self(agent, search_str.unbind());
            // 4. Let pos be ? ToIntegerOrInfinity(position).
            // 5. Assert: If position is undefined, then pos is 0.
            let pos = usize_from_i64(
                to_integer_or_infinity(agent, position.get(agent), gc.reborrow())
                    .unbind()?
                    .into_i64()
                    .max(0),
            );

            let nogc = gc.nogc();
            (
                s.get(agent).bind(nogc),
                search_str.get(agent).bind(nogc),
                pos,
            )
        };

        Ok(Self::index_of_from(agent, s, search_str, pos))
    }

    /// ### [22.1.3.10 String.prototype.isWellFormed ( )](https://tc39.es/ecma262/#sec-string.prototype.iswellformed)
    fn is_well_formed<'gc>(
        agent: &mut Agent,
        this_value: Value,
        _: ArgumentsList,
        gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        // 1. Let O be ? RequireObjectCoercible(this value).
        let o = require_object_coercible(agent, this_value, gc.nogc())
            .unbind()?
            .bind(gc.nogc());
        // 2. Let S be ? ToString(O).
        let s = to_string(agent, o.unbind(), gc)?;

        // 3. Return IsStringWellFormedUnicode(S).
        Ok(Value::Boolean(s.as_str_(agent).is_some()))
    }

    /// ### [22.1.3.11 String.prototype.lastIndexOf ( searchString \[ , position \] )](https://tc39.es/ecma262/#sec-string.prototype.lastindexof)
    ///
    /// > NOTE 1: If _searchString_ appears as a substring of the result of
    /// > converting this object to a String at one or more indices that are
    /// > smaller than or equal to _position_, then the greatest such index is
    /// > returned; otherwise, **`-1𝔽`** is returned. If position is
    /// > **undefined**, the length of the String value is assumed, so as to
    /// > search all of the String.
    ///
    /// > NOTE 2: This method is intentionally generic; it does not require
    /// > that its this value be a String object. Therefore it can be
    /// > transferred to other kinds of objects for use as a method.
    fn last_index_of<'gc>(
        agent: &mut Agent,
        this_value: Value,
        args: ArgumentsList,
        mut gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        let nogc = gc.nogc();
        let this_value = this_value.bind(nogc);
        let search_string = args.get(0).bind(nogc);
        let position = args.get(1).bind(nogc);

        let (s, search_str, pos) = if let (Ok(s), Ok(search_str), Value::Undefined) = (
            String::try_from(this_value),
            String::try_from(search_string),
            position,
        ) {
            (s, search_str, usize::MAX)
        } else if let (Ok(s), Ok(search_str), Value::Integer(position)) = (
            String::try_from(this_value),
            String::try_from(search_string),
            position,
        ) {
            (s, search_str, usize_from_i64(position.into_i64().max(0)))
        } else {
            let search_string = search_string.scope(agent, nogc);
            let position = position.scope(agent, nogc);
            // 1. Let O be ? RequireObjectCoercible(this value).
            let o = require_object_coercible(agent, this_value, nogc)
                .unbind()?
                .bind(nogc);
            // 2. Let S be ? ToString(O).
            let s = to_string(agent, o.unbind(), gc.reborrow())
                .unbind()?
                .scope(agent, gc.nogc());
            // 3. Let searchStr be ? ToString(searchString).
            let mut search_str = to_string(agent, search_string.get(agent), gc.reborrow())
                .unbind()?
                .bind(gc.nogc());

            let position = position.get(agent).bind(gc.nogc());
            let pos = if position.is_undefined() {
                // 5. Assert: If position is undefined, then numPos is NaN.
                // 6. If numPos is NaN, let pos be +∞;
                usize::MAX
            } else if let Value::Integer(position) = position {
                usize_from_i64(position.into_i64().max(0))
            } else {
                // 4. Let numPos be ? ToNumber(position).
                let scoped_search_str = search_str.scope(agent, gc.nogc());
                let num_pos = to_number(agent, position.unbind(), gc.reborrow())
                    .unbind()?
                    .bind(gc.nogc());
                search_str = scoped_search_str.get(agent).bind(gc.nogc());
                if num_pos.is_nan_(agent) {
                    // 6. If numPos is NaN, let pos be +∞;
                    usize::MAX
                } else {
                    // otherwise, let pos be! ToIntegerOrInfinity(numPos).
                    usize_from_i64(
                        to_integer_or_infinity_number(agent, num_pos)
                            .into_i64()
                            .max(0),
                    )
                }
            };

            (s.get(agent).bind(gc.nogc()), search_str, pos)
        };

        // 7. Let len be the length of S.
        // 8. Let searchLen be the length of searchStr.
        // 9. Let start be the result of clamping pos between 0 and len - searchLen.
        // 10. Let result be StringLastIndexOf(S, searchStr, start).
        // NOTE: If start >= (len - searchLen), there is a last index if and
        // only if start.endsWith(searchLen).
        // 11. If result is not-found, return -1𝔽.
        // 12. Return 𝔽(result).
        if let Some(result) = s.last_index_of_(agent, search_str, pos) {
            Ok(Number::try_from(result).unwrap().into())
        } else {
            Ok(Number::from(-1).into())
        }
    }

    /// ### [22.1.3.12 String.prototype.localeCompare ( that \[ , reserved1 \[ , reserved2 \] \] )](https://tc39.es/ecma262/#sec-string.prototype.localecompare)
    ///
    /// An ECMAScript implementation that includes the ECMA-402
    /// Internationalization API must implement this method as specified in the
    /// ECMA-402 specification. If an ECMAScript implementation does not
    /// include the ECMA-402 API the following specification of this method is
    /// used:
    ///
    /// This method returns a Number other than NaN representing the result of
    /// an implementation-defined locale-sensitive String comparison of the
    /// this value (converted to a String S) with that (converted to a String
    /// thatValue). The result is intended to correspond with a sort order of
    /// String values according to conventions of the host environment's
    /// current locale, and will be negative when S is ordered before
    /// thatValue, positive when S is ordered after thatValue, and zero in all
    /// other cases (representing no relative ordering between S and
    /// thatValue).
    ///
    /// Before performing the comparisons, this method performs the following
    /// steps to prepare the Strings:
    ///
    /// ```text
    /// 1. Let O be ? RequireObjectCoercible(this value).
    /// 2. Let S be ? ToString(O).
    /// 3. Let thatValue be ? ToString(that).
    /// ```
    ///
    /// The meaning of the optional second and third parameters to this method
    /// are defined in the ECMA-402 specification; implementations that do not
    /// include ECMA-402 support must not assign any other interpretation to
    /// those parameter positions.
    ///
    /// The actual return values are implementation-defined to permit encoding
    /// additional information in them, but this method, when considered as a
    /// method of two arguments, is required to be a consistent comparator
    /// defining a total ordering on the set of all Strings. This method is
    /// also required to recognize and honour canonical equivalence according
    /// to the Unicode Standard, including returning +0𝔽 when comparing
    /// distinguishable Strings that are canonically equivalent.
    ///
    /// > NOTE 1: This method itself is not directly suitable as an argument to
    /// > `Array.prototype.sort` because the latter requires a function of two
    /// > arguments.
    ///
    /// > NOTE 2: This method may rely on whatever language- and/or
    /// > locale-sensitive comparison functionality is available to the
    /// > ECMAScript environment from the host environment, and is intended to
    /// > compare according to the conventions of the host environment's
    /// > current locale. However, regardless of comparison capabilities, this
    /// > method must recognize and honour canonical equivalence according to
    /// > the Unicode Standard—for example, the following comparisons must all
    /// > return +0𝔽:
    /// >
    /// > ```javascript
    /// > // Å ANGSTROM SIGN vs.
    /// > // Å LATIN CAPITAL LETTER A + COMBINING RING ABOVE
    /// > "\u212B".localeCompare("A\u030A")
    /// >
    /// > // Ω OHM SIGN vs.
    /// > // Ω GREEK CAPITAL LETTER OMEGA
    /// > "\u2126".localeCompare("\u03A9")
    /// >
    /// > // ṩ LATIN SMALL LETTER S WITH DOT BELOW AND DOT ABOVE vs.
    /// > // ṩ LATIN SMALL LETTER S + COMBINING DOT ABOVE + COMBINING DOT BELOW
    /// > "\u1E69".localeCompare("s\u0307\u0323")
    /// >
    /// > // ḍ̇ LATIN SMALL LETTER D WITH DOT ABOVE + COMBINING DOT BELOW vs.
    /// > // ḍ̇ LATIN SMALL LETTER D WITH DOT BELOW + COMBINING DOT ABOVE
    /// > "\u1E0B\u0323".localeCompare("\u1E0D\u0307")
    /// >
    /// > // 가 HANGUL CHOSEONG KIYEOK + HANGUL JUNGSEONG A vs.
    /// > // 가 HANGUL SYLLABLE GA
    /// > "\u1100\u1161".localeCompare("\uAC00")
    /// > ```
    /// >
    /// > For a definition and discussion of canonical equivalence see the
    /// > Unicode Standard, chapters 2 and 3, as well as Unicode Standard Annex
    /// > #15, Unicode Normalization Forms and Unicode Technical Note #5,
    /// > Canonical Equivalence in Applications. Also see Unicode Technical
    /// > Standard #10, Unicode Collation Algorithm.
    /// >
    /// > It is recommended that this method should not honour Unicode
    /// > compatibility equivalents or compatibility decompositions as defined
    /// > in the Unicode Standard, chapter 3, section 3.7.
    ///
    /// > NOTE 3: This method is intentionally generic; it does not require
    /// > that its this value be a String object. Therefore, it can be
    /// > transferred to other kinds of objects for use as a method.
    fn locale_compare<'gc>(
        agent: &mut Agent,
        this_value: Value,
        args: ArgumentsList,
        mut gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        let this_value = this_value.bind(gc.nogc());
        let that = args.get(0).bind(gc.nogc());
        let (s, that_value) = if let (Ok(s), Ok(that_value)) =
            (String::try_from(this_value), String::try_from(that))
        {
            (s, that_value)
        } else {
            let scoped_that = that.scope(agent, gc.nogc());
            // 1. Let O be ? RequireObjectCoercible(this value).
            let o = require_object_coercible(agent, this_value, gc.nogc())
                .unbind()?
                .bind(gc.nogc());
            // 2. Let S be ? ToString(O).
            let s = to_string(agent, o.unbind(), gc.reborrow())
                .unbind()?
                .bind(gc.nogc());
            let that = scoped_that.get(agent).bind(gc.nogc());
            let s = scoped_that.replace_self(agent, s.unbind());
            // 3. Let thatValue be ? ToString(that).
            let that_value = to_string(agent, that.unbind(), gc.reborrow())
                .unbind()?
                .bind(gc.nogc());
            let s = s.take(agent).bind(gc.nogc());
            (s, that_value)
        };
        match s.as_wtf8_(agent).cmp(&that_value.as_wtf8_(agent)) {
            Ordering::Less => Ok((-1).into()),
            Ordering::Equal => Ok(0.into()),
            Ordering::Greater => Ok(1.into()),
        }
    }

    /// ### [22.1.3.13 String.prototype.match ( regexp )](https://tc39.es/ecma262/#sec-string.prototype.match)
    ///
    /// > NOTE: This method is intentionally generic; it does not require that
    /// > its this value be a String object. Therefore, it can be transferred
    /// > to other kinds of objects for use as a method.
    #[cfg(feature = "regexp")]
    fn r#match<'gc>(
        agent: &mut Agent,
        this_value: Value,
        arguments: ArgumentsList,
        mut gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        let regexp = arguments.get(0).bind(gc.nogc());
        let scoped_regexp = regexp.scope(agent, gc.nogc());

        // 1. Let O be ? RequireObjectCoercible(this value).
        let o = require_object_coercible(agent, this_value, gc.nogc())
            .unbind()?
            .bind(gc.nogc());
        let o = o.scope(agent, gc.nogc());
        // See: https://github.com/tc39/ecma262/pull/3009
        // 2. If regexp is an Object, then
        if let Ok(regexp) = Object::try_from(regexp) {
            // a. Let matcher be ? GetMethod(regexp, %Symbol.match%).
            let matcher = get_object_method(
                agent,
                regexp.unbind(),
                WellKnownSymbols::Match.to_property_key(),
                gc.reborrow(),
            )
            .unbind()?
            .bind(gc.nogc());
            // b. If matcher is not undefined, then
            if let Some(matcher) = matcher {
                // i. Return ? Call(matcher, regexp, « O »).
                return call_function(
                    agent,
                    matcher.unbind(),
                    scoped_regexp.take(agent),
                    Some(ArgumentsList::from_mut_value(&mut o.take(agent))),
                    gc,
                );
            }
        }
        // 3. Let S be ? ToString(O).
        let s = to_string(agent, o.take(agent), gc.reborrow())
            .unbind()?
            .scope(agent, gc.nogc());
        // 4. Let rx be ? RegExpCreate(regexp, undefined).
        let rx = reg_exp_create(agent, scoped_regexp, None, gc.reborrow())
            .unbind()?
            .bind(gc.nogc());
        // 5. Return ? Invoke(rx, %Symbol.match%, « S »).
        invoke(
            agent,
            rx.unbind().into(),
            WellKnownSymbols::Match.to_property_key(),
            Some(ArgumentsList::from_mut_value(&mut s.take(agent).into())),
            gc,
        )
    }

    /// ### [22.1.3.14 String.prototype.matchAll ( regexp )](https://tc39.es/ecma262/#sec-string.prototype.matchall)
    ///
    /// This method performs a regular expression match of the String
    /// representing the this value against regexp and returns an iterator that
    /// yields match results. Each match result is an Array containing the
    /// matched portion of the String as the first element, followed by the
    /// portions matched by any capturing groups. If the regular expression
    /// never matches, the returned iterator does not yield any match results.
    ///
    /// > NOTE 1: This method is intentionally generic, it does not require
    /// > that its this value be a String object. Therefore, it can be
    /// > transferred to other kinds of objects for use as a method.
    ///
    /// > NOTE 2: Similarly to `String.prototype.split`,
    /// > `String.prototype.matchAll` is designed to typically act without
    /// > mutating its inputs.
    #[cfg(feature = "regexp")]
    fn match_all<'gc>(
        agent: &mut Agent,
        this_value: Value,
        args: ArgumentsList,
        mut gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        let regexp = args.get(0).bind(gc.nogc());
        let scoped_regexp = regexp.scope(agent, gc.nogc());
        // 1. Let O be ? RequireObjectCoercible(this value).
        let o = require_object_coercible(agent, this_value, gc.nogc())
            .unbind()?
            .scope(agent, gc.nogc());
        // See: https://github.com/tc39/ecma262/pull/3009
        // 2. If regexp is an Object, then
        if let Ok(mut regexp) = Object::try_from(regexp) {
            // a. Let isRegExp be ? IsRegExp(regexp).
            let is_reg_exp = is_reg_exp(agent, regexp.unbind().into(), gc.reborrow())
                .unbind()?
                .bind(gc.nogc());

            regexp = Object::try_from(scoped_regexp.get(agent).bind(gc.nogc()))
                .expect("regexp is an Object");

            // b. If isRegExp is true, then
            if is_reg_exp {
                // i. Let flags be ? Get(regexp, "flags").
                let flags = get(
                    agent,
                    regexp.unbind(),
                    BUILTIN_STRING_MEMORY.flags.to_property_key(),
                    gc.reborrow(),
                )
                .unbind()?
                .bind(gc.nogc());
                // ii. Perform ? RequireObjectCoercible(flags).
                let flags = require_object_coercible(agent, flags, gc.nogc())
                    .unbind()?
                    .bind(gc.nogc());
                // iii. If ? ToString(flags) does not contain "g",
                let flags = to_string(agent, flags.unbind(), gc.reborrow())
                    .unbind()?
                    .bind(gc.nogc());
                if !flags.as_bytes_(agent).contains(&b'g') {
                    // throw a TypeError exception.
                    return Err(agent.throw_exception_with_static_message(
                        ExceptionType::TypeError,
                        "replaceAll must be called with a global RegExp",
                        gc.into_nogc(),
                    ));
                }
                regexp = Object::try_from(scoped_regexp.get(agent).bind(gc.nogc()))
                    .expect("regexp is an Object");
            }
            // c. Let matcher be ? GetMethod(regexp, %Symbol.matchAll%).
            let matcher = get_object_method(
                agent,
                regexp.unbind(),
                WellKnownSymbols::MatchAll.to_property_key(),
                gc.reborrow(),
            )
            .unbind()?
            .bind(gc.nogc());
            // d. If matcher is not undefined, then
            if let Some(matcher) = matcher {
                // i. Return ? Call(matcher, regexp, « O »).
                return call_function(
                    agent,
                    matcher.unbind(),
                    scoped_regexp.take(agent),
                    Some(ArgumentsList::from_mut_value(&mut o.take(agent))),
                    gc,
                );
            }
        }
        // 3. Let S be ? ToString(O).
        let s = to_string(agent, o.take(agent), gc.reborrow())
            .unbind()?
            .scope(agent, gc.nogc());
        // 4. Let rx be ? RegExpCreate(regexp, "g").
        let rx = reg_exp_create(
            agent,
            scoped_regexp,
            Some(String::from_small_string("g")),
            gc.reborrow(),
        )
        .unbind()?
        .bind(gc.nogc());
        let s = s.take(agent).bind(gc.nogc());
        // 5. Return ? Invoke(rx, %Symbol.matchAll%, « S »).
        invoke(
            agent,
            rx.unbind().into(),
            WellKnownSymbols::MatchAll.to_property_key(),
            Some(ArgumentsList::from_mut_value(&mut s.unbind().into())),
            gc,
        )
    }

    /// ### [22.1.3.15 String.prototype.normalize ( \[ form \] )](https://tc39.es/ecma262/#sec-string.prototype.normalize)
    ///
    /// > NOTE: This method is intentionally generic, it does not require that
    /// > its this value be a String object. Therefore, it can be transferred
    /// > to other kinds of objects for use as a method.
    fn normalize<'gc>(
        agent: &mut Agent,
        this_value: Value,
        arguments: ArgumentsList,
        mut gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        let nogc = gc.nogc();
        let mut form = arguments.get(0).bind(nogc);

        // 1. Let O be ? RequireObjectCoercible(this value).
        let o = require_object_coercible(agent, this_value, nogc)
            .unbind()?
            .bind(nogc);

        // 2. Let S be ? ToString(O).
        let mut s = if let Some(s) = try_result_into_js(try_to_string(agent, o, nogc))
            .unbind()?
            .bind(gc.nogc())
        {
            s
        } else {
            let scoped_form = form.scope(agent, nogc);
            let s = to_string(agent, o.unbind(), gc.reborrow())
                .unbind()?
                .bind(gc.nogc());
            form = scoped_form.get(agent).bind(gc.nogc());
            s
        };

        // 3. If form is undefined, let f be "NFC".
        let f = if form.is_undefined() {
            NormalizeForm::Nfc
        } else {
            // 4. Else, let f be ? ToString(form).
            let f = if let Some(f) = try_result_into_js(try_to_string(agent, form, gc.nogc()))
                .unbind()?
                .bind(gc.nogc())
            {
                f
            } else {
                let scoped_s = s.scope(agent, gc.nogc());
                let f = to_string(agent, form.unbind(), gc.reborrow())
                    .unbind()?
                    .bind(gc.nogc());
                s = scoped_s.get(agent).bind(gc.nogc());
                f
            };
            let form_result = f.as_str_(agent).ok_or(()).and_then(NormalizeForm::from_str);
            match form_result {
                Ok(form) => form,
                // 5. If f is not one of "NFC", "NFD", "NFKC", or "NFKD", throw a RangeError exception.
                Err(()) => {
                    return Err(agent.throw_exception_with_static_message(
                        ExceptionType::RangeError,
                        "The normalization form should be one of NFC, NFD, NFKC, NFKD.",
                        gc.into_nogc(),
                    ));
                }
            }
        };

        // 6. Let ns be the String value that is the result of normalizing S
        //    into the normalization form named by f as specified in the latest
        //    Unicode Standard, Normalization Forms.
        match unicode_normalize(&s.to_string_lossy_(agent), f) {
            // 7. Return ns.
            None => Ok(s.unbind().into()),
            Some(ns) => Ok(Value::from_string(agent, ns, gc.into_nogc())),
        }
    }

    /// ### [22.1.3.16 String.prototype.padEnd ( maxLength \[ , fillString \] )](https://tc39.es/ecma262/#sec-string.prototype.padend)
    fn pad_end<'gc>(
        agent: &mut Agent,
        this_value: Value,
        arguments: ArgumentsList,
        gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        let nogc = gc.nogc();
        let max_length = arguments.get(0).bind(nogc);
        let fill_string = arguments.get(1).bind(nogc);

        // 1. Let O be ? RequireObjectCoercible(this value).
        let o = require_object_coercible(agent, this_value, nogc)
            .unbind()?
            .bind(nogc);

        // 2. Return ? StringPaddingBuiltinsImpl(O, maxLength, fillString, end).
        string_padding_builtins_impl(
            agent,
            o.unbind(),
            max_length.unbind(),
            fill_string.unbind(),
            false,
            gc,
        )
    }

    /// ### [22.1.3.17 String.prototype.padStart ( maxLength \[ , fillString \] )](https://tc39.es/ecma262/#sec-string.prototype.padstart)
    fn pad_start<'gc>(
        agent: &mut Agent,
        this_value: Value,
        arguments: ArgumentsList,
        gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        let nogc = gc.nogc();
        let max_length = arguments.get(0).bind(nogc);
        let fill_string = arguments.get(1).bind(nogc);

        // 1. Let O be ? RequireObjectCoercible(this value).
        let o = require_object_coercible(agent, this_value, nogc)
            .unbind()?
            .bind(nogc);

        // 2. Return ? StringPaddingBuiltinsImpl(O, maxLength, fillString, start).
        string_padding_builtins_impl(
            agent,
            o.unbind(),
            max_length.unbind(),
            fill_string.unbind(),
            true,
            gc,
        )
    }

    /// ### [22.1.3.18 String.prototype.repeat ( count )](https://tc39.es/ecma262/#sec-string.prototype.repeat)
    ///
    /// > NOTE 1: This method creates the String value consisting of the code
    /// > units of the this value (converted to String) repeated count times.
    ///
    /// > NOTE 2: This method is intentionally generic; it does not require
    /// > that its this value be a String object. Therefore, it can be
    /// > transferred to other kinds of objects for use as a method.
    fn repeat<'gc>(
        agent: &mut Agent,
        this_value: Value,
        arguments: ArgumentsList,
        mut gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        let nogc = gc.nogc();
        let this_value = this_value.bind(nogc);
        let count = arguments.get(0).scope(agent, nogc);

        // 1. Let O be ? RequireObjectCoercible(this value).
        let o = require_object_coercible(agent, this_value, nogc)
            .unbind()?
            .bind(nogc);

        // 2. Let S be ? ToString(O).
        let mut s = to_string(agent, o.unbind(), gc.reborrow())
            .unbind()?
            .bind(gc.nogc());

        // 3. Let n be ? ToIntegerOrInfinity(count).
        let count = count.take(agent);
        let n = if let Some(n) =
            try_result_into_js(try_to_integer_or_infinity(agent, count, gc.nogc())).unbind()?
        {
            n
        } else {
            let scoped_s = s.scope(agent, gc.nogc());
            let result = to_integer_or_infinity(agent, count, gc.reborrow()).unbind()?;
            s = scoped_s.get(agent).bind(gc.nogc());
            result
        };

        // 4. If n < 0 or n = +∞, throw a RangeError exception.
        if n.is_pos_infinity() {
            return Err(agent.throw_exception_with_static_message(
                ExceptionType::RangeError,
                "count must be less than infinity",
                gc.into_nogc(),
            ));
        }

        let n = n.into_i64();

        if n < 0 {
            return Err(agent.throw_exception_with_static_message(
                ExceptionType::RangeError,
                "count must not be negative",
                gc.into_nogc(),
            ));
        }

        // 5. If n = 0, return the empty String.
        if n == 0 || s.is_empty_string() {
            return Ok(String::EMPTY_STRING.into());
        }

        if n == 1 {
            return Ok(s.unbind().into());
        }

        agent
            .check_string_size(
                s.utf16_len_(agent).saturating_mul(usize_from_i64(n)),
                s.len_(agent).saturating_mul(usize_from_i64(n)),
                gc.nogc(),
            )
            .unbind()?;
        // 6. Return the String value that is made from n copies of S appended together.
        let s = s.unbind();
        let gc = gc.into_nogc();
        Ok(Self::repeat_of(agent, s.bind(gc), usize_from_i64(n), gc).into())
    }

    /// `n` copies of a String appended together. A lone surrogate of the
    /// String stays one, and a trail surrogate it starts with makes a pair
    /// with a lead surrogate it ends with.
    fn repeat_of<'gc>(
        agent: &mut Agent,
        s: String<'gc>,
        n: usize,
        gc: NoGcScope<'gc, '_>,
    ) -> String<'gc> {
        let text = s.as_wtf8_(agent);
        if let Some(text) = text.as_str() {
            // No surrogate in it, so nothing joins where two copies meet:
            // the copies are its bytes, `n` times, where appending them one
            // by one looked for a surrogate at both ends of every seam (two
            // thirds of `"-".repeat(n)`).
            return String::from_wtf8_buf(agent, Wtf8Buf::from_string(text.repeat(n)), gc);
        }
        let mut buf = Wtf8Buf::with_capacity(text.len().saturating_mul(n));
        for _ in 0..n {
            buf.push_wtf8(text);
        }
        String::from_wtf8_buf(agent, buf, gc)
    }

    /// ### [22.1.3.19 String.prototype.replace ( searchValue, replaceValue )](https://tc39.es/ecma262/#sec-string.prototype.replace)
    ///
    /// > NOTE: This method is intentionally generic; it does not require that
    /// > its this value be a String object. Therefore, it can be transferred
    /// > to other kinds of objects for use as a method.
    fn replace<'gc>(
        agent: &mut Agent,
        this_value: Value,
        args: ArgumentsList,
        mut gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        let nogc = gc.nogc();
        let this_value = this_value.bind(nogc);
        let search_value = args.get(0).bind(nogc);
        let replace_value = args.get(1).scope(agent, nogc);

        // 1. Let O be ? RequireObjectCoercible(this value).
        let o = require_object_coercible(agent, this_value, nogc)
            .unbind()?
            .scope(agent, nogc);

        let scoped_search_value = search_value.scope(agent, nogc);
        // See: https://github.com/tc39/ecma262/pull/3009
        // 2. If searchValue is an Object, then
        #[cfg(feature = "regexp")]
        if let Ok(search_value) = Object::try_from(search_value) {
            // a. Let replacer be ? GetMethod(searchValue, %Symbol.replace%).
            let symbol = WellKnownSymbols::Replace.into();
            let replacer = get_object_method(agent, search_value.unbind(), symbol, gc.reborrow())
                .unbind()?
                .bind(gc.nogc());

            // b. If replacer is not undefined, Return ? Call(replacer, searchValue, « O, replaceValue »).
            if let Some(replacer) = replacer {
                return call_function(
                    agent,
                    replacer.unbind(),
                    scoped_search_value.get(agent),
                    Some(ArgumentsList::from_mut_slice(&mut [
                        o.get(agent),
                        replace_value.get(agent),
                    ])),
                    gc,
                );
            }
        }

        // 3. Let s be ? ToString(O).
        let s = to_string(agent, o.get(agent), gc.reborrow())
            .unbind()?
            .scope(agent, gc.nogc());

        // 4. Let searchString be ? ToString(searchValue).
        let search_string = to_string(agent, scoped_search_value.get(agent), gc.reborrow())
            .unbind()?
            .bind(gc.nogc());

        let search_string = search_string.scope(agent, gc.nogc());
        replace_string_matches(agent, s, search_string, replace_value, false, gc)
    }

    /// ### [22.1.3.20 String.prototype.replaceAll ( searchValue, replaceValue )](https://tc39.es/ecma262/#sec-string.prototype.replaceall)
    fn replace_all<'gc>(
        agent: &mut Agent,
        this_value: Value,
        args: ArgumentsList,
        mut gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        let nogc = gc.nogc();
        let this_value = this_value.bind(nogc);
        let search_value = args.get(0).bind(nogc);
        let replace_value = args.get(1).scope(agent, nogc);
        // 1. Let O be ? RequireObjectCoercible(this value).
        let o = require_object_coercible(agent, this_value, nogc)
            .unbind()?
            .scope(agent, nogc);

        let scoped_search_value = search_value.scope(agent, nogc);

        // 2. If searchValue is an Object, then
        #[cfg(feature = "regexp")]
        if let Ok(mut search_value) = Object::try_from(search_value) {
            // a. Let isRegExp be ? IsRegExp(searchValue).
            let is_reg_exp = is_reg_exp(agent, search_value.unbind().into(), gc.reborrow())
                .unbind()?
                .bind(gc.nogc());

            search_value = Object::try_from(scoped_search_value.get(agent).bind(gc.nogc()))
                .expect("search_value is an Object");

            // b. If isRegExp is true, then
            if is_reg_exp {
                // i. Let flags be ? Get(searchValue, "flags").
                let flags = get(
                    agent,
                    search_value.unbind(),
                    BUILTIN_STRING_MEMORY.flags.to_property_key(),
                    gc.reborrow(),
                )
                .unbind()?
                .bind(gc.nogc());
                // ii. Perform ? RequireObjectCoercible(flags).
                let flags = require_object_coercible(agent, flags, gc.nogc())
                    .unbind()?
                    .bind(gc.nogc());
                // iii. If ? ToString(flags) does not contain "g",
                let flags = to_string(agent, flags.unbind(), gc.reborrow())
                    .unbind()?
                    .bind(gc.nogc());
                if !flags.as_bytes_(agent).contains(&b'g') {
                    // throw a TypeError exception.
                    return Err(agent.throw_exception_with_static_message(
                        ExceptionType::TypeError,
                        "replaceAll must be called with a global RegExp",
                        gc.into_nogc(),
                    ));
                }
                search_value = Object::try_from(scoped_search_value.get(agent).bind(gc.nogc()))
                    .expect("search_value is an Object");
            }

            // c. Let replacer be ? GetMethod(searchValue, %Symbol.replace%).
            let symbol = WellKnownSymbols::Replace.into();
            let replacer = get_object_method(agent, search_value.unbind(), symbol, gc.reborrow())
                .unbind()?
                .bind(gc.nogc());

            // d. If replacer is not undefined, Return ? Call(replacer, searchValue, « O, replaceValue »).
            if let Some(replacer) = replacer {
                return call_function(
                    agent,
                    replacer.unbind(),
                    scoped_search_value.get(agent),
                    Some(ArgumentsList::from_mut_slice(&mut [
                        o.get(agent),
                        replace_value.get(agent),
                    ])),
                    gc,
                );
            }
        }

        // 3. Let s be ? ToString(O).
        let s = to_string(agent, o.get(agent), gc.reborrow())
            .unbind()?
            .scope(agent, gc.nogc());

        // 4. Let searchString be ? ToString(searchValue).
        let search_string = to_string(agent, scoped_search_value.get(agent), gc.reborrow())
            .unbind()?
            .scope(agent, gc.nogc());
        replace_string_matches(agent, s, search_string, replace_value, true, gc)
    }

    /// ### [22.1.3.21 String.prototype.search ( regexp )](https://tc39.es/ecma262/#sec-string.prototype.search)
    ///
    /// > NOTE: This method is intentionally generic; it does not require that
    /// > its this value be a String object. Therefore, it can be transferred
    /// > to other kinds of objects for use as a method.
    #[cfg(feature = "regexp")]
    fn search<'gc>(
        agent: &mut Agent,
        this_value: Value,
        args: ArgumentsList,
        mut gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        let regexp = args.get(0).bind(gc.nogc());
        // 1. Let O be ? RequireObjectCoercible(this value).
        let mut o = require_object_coercible(agent, this_value, gc.nogc())
            .unbind()?
            .bind(gc.nogc());
        let scoped_regexp = regexp.scope(agent, gc.nogc());
        // See: https://github.com/tc39/ecma262/pull/3009
        // 2. If regexp is an Object, then
        if let Ok(regexp) = Object::try_from(regexp) {
            let scoped_o = o.scope(agent, gc.nogc());
            // a. Let searcher be ? GetMethod(regexp, %Symbol.search%).
            let searcher = get_object_method(
                agent,
                regexp.unbind(),
                WellKnownSymbols::Search.to_property_key(),
                gc.reborrow(),
            )
            .unbind()?
            .bind(gc.nogc());
            o = scoped_o.take(agent).bind(gc.nogc());
            // b. If searcher is not undefined, then
            if let Some(searcher) = searcher {
                let regexp = scoped_regexp.take(agent).bind(gc.nogc());
                // i. Return ? Call(searcher, regexp, « O »).
                return call_function(
                    agent,
                    searcher.unbind(),
                    regexp.unbind(),
                    Some(ArgumentsList::from_mut_value(&mut o.unbind())),
                    gc,
                );
            }
        }
        // 3. Let string be ? ToString(O).
        let string = to_string(agent, o.unbind(), gc.reborrow())
            .unbind()?
            .scope(agent, gc.nogc());
        // 4. Let rx be ? RegExpCreate(regexp, undefined).
        let rx = reg_exp_create(agent, scoped_regexp, None, gc.reborrow())
            .unbind()?
            .bind(gc.nogc());
        let string = string.take(agent).bind(gc.nogc());
        // 5. Return ? Invoke(rx, %Symbol.search%, « string »).
        invoke(
            agent,
            rx.unbind().into(),
            WellKnownSymbols::Search.to_property_key(),
            Some(ArgumentsList::from_mut_value(&mut string.unbind().into())),
            gc,
        )
    }

    /// ### [22.1.3.22 String.prototype.slice ( start, end )](https://tc39.es/ecma262/#sec-string.prototype.slice)
    ///
    /// > NOTE: This method is intentionally generic; it does not require that
    /// > its this value be a String object. Therefore, it can be transferred
    /// > to other kinds of objects for use as a method.
    fn slice<'gc>(
        agent: &mut Agent,
        this_value: Value,
        args: ArgumentsList,
        mut gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        let nogc = gc.nogc();
        let this_value = this_value.bind(nogc);
        // A String and integral positions: nothing is converted.
        if let (Ok(s), Value::Integer(start)) = (String::try_from(this_value), args.get(0)) {
            let end = match args.get(1) {
                Value::Undefined => Some(None),
                Value::Integer(end) => Some(Some(end.into_i64())),
                _ => None,
            };
            if let Some(end) = end {
                let (s, start) = (s.unbind(), start.into_i64());
                let gc = gc.into_nogc();
                return Ok(Self::slice_of(agent, s.bind(gc), start, end, gc).into());
            }
        }
        let start = args.get(0).scope(agent, nogc);
        let end = args.get(1).scope(agent, nogc);
        // 1. Let O be ? RequireObjectCoercible(this value).
        let o = require_object_coercible(agent, this_value, nogc)
            .unbind()?
            .bind(nogc);
        // 2. Let S be ? ToString(O).
        let s = to_string(agent, o.unbind(), gc.reborrow())
            .unbind()?
            .scope(agent, gc.nogc());

        // 3. Let len be the length of S.
        // 4. Let intStart be ? ToIntegerOrInfinity(start).
        let int_start = to_integer_or_infinity(agent, start.get(agent), gc.reborrow()).unbind()?;
        // 5. If intStart = -∞, let from be 0.
        // NOTE: We use `None` when `from` would be `len` in the spec.
        let from = if int_start.is_neg_infinity() {
            Some(0)
        } else if int_start.is_negative() {
            // 6. Else if intStart < 0, let from be max(len + intStart, 0).
            let len = i64::try_from(s.get(agent).utf16_len_(agent)).unwrap();
            let int_start = int_start.into_i64();
            Some(usize_from_i64((len + int_start).max(0)))
        } else {
            // 7. Else, let from be min(intStart, len).
            let len = s.get(agent).utf16_len_(agent);
            let int_start = usize_from_i64(int_start.into_i64());
            if int_start >= len {
                None
            } else {
                Some(int_start)
            }
        };

        // 8. If end is undefined, let intEnd be len; else let intEnd be ? ToIntegerOrInfinity(end).
        // NOTE: We use `None` when `to` would be `len` in the spec.
        let end = end.get(agent).bind(gc.nogc());
        let to = if end.is_undefined() {
            None
        } else {
            let int_end = to_integer_or_infinity(agent, end.unbind(), gc.reborrow()).unbind()?;
            // 9. If intEnd = -∞, let to be 0.
            if int_end.is_neg_infinity() {
                Some(0)
            } else if int_end.is_negative() {
                // 10. Else if intEnd < 0, let to be max(len + intEnd, 0).
                let len = i64::try_from(s.get(agent).utf16_len_(agent)).unwrap();
                let int_end = int_end.into_i64();
                Some(usize_from_i64((len + int_end).max(0)))
            } else {
                // 11. Else, let to be min(intEnd, len).
                let len = s.get(agent).utf16_len_(agent);
                let int_end = usize_from_i64(int_end.into_i64());
                if int_end >= len { None } else { Some(int_end) }
            }
        };

        let gc = gc.into_nogc();
        let s = s.get(agent).bind(gc);

        // 12. If from ≥ to, return the empty String.
        // 13. Return the substring of S from from to to.
        match (from, to) {
            (None, _) => Ok(String::EMPTY_STRING.into()),
            (Some(0), None) => Ok(s.into()),
            (Some(from_idx), to_idx) => {
                let to_idx = to_idx.unwrap_or_else(|| s.utf16_len_(agent));
                Ok(s.utf16_substring(agent, from_idx, to_idx, gc).into())
            }
        }
    }

    /// ### [22.1.3.23 String.prototype.split ( separator, limit )](https://tc39.es/ecma262/#sec-string.prototype.split)
    ///
    /// > NOTE 1: The value of separator may be an empty String. In this case,
    /// > separator does not match the empty substring at the beginning or end
    /// > of the input String, nor does it match the empty substring at the end
    /// > of the previous separator match. If separator is the empty String,
    /// > the String is split up into individual code unit elements; the length
    /// > of the result array equals the length of the String, and each
    /// > substring contains one code unit.
    /// >
    /// > If the this value is (or converts to) the empty String, the result
    /// > depends on whether separator can match the empty String. If it can,
    /// > the result array contains no elements. Otherwise, the result array
    /// > contains one element, which is the empty String.
    /// >
    /// > If separator is undefined, then the result array contains just one
    /// > String, which is the this value (converted to a String). If limit is
    /// > not undefined, then the output array is truncated so that it contains
    /// > no more than limit elements.
    ///
    /// > NOTE 2: This method is intentionally generic; it does not require
    /// > that its this value be a String object. Therefore, it can be
    /// > transferred to other kinds of objects for use as a method.
    fn split<'gc>(
        agent: &mut Agent,
        this_value: Value,
        args: ArgumentsList,
        mut gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        let nogc = gc.nogc();
        let this_value = this_value.bind(nogc);
        let separator = args.get(0).bind(nogc);
        let scoped_separator = separator.scope(agent, nogc);
        let limit = args.get(1).scope(agent, nogc);
        // 1. Let O be ? RequireObjectCoercible(this value).
        let o = require_object_coercible(agent, this_value, nogc)
            .unbind()?
            .scope(agent, nogc);

        // 2. If separator is an object, then
        #[cfg(feature = "regexp")]
        if let Ok(separator) = Object::try_from(separator) {
            let symbol = WellKnownSymbols::Split.into();
            // a. Let splitter be ? GetMethod(separator, %Symbol.split%).
            let splitter = get_object_method(agent, separator.unbind(), symbol, gc.reborrow())
                .unbind()?
                .bind(gc.nogc());

            // b. If splitter is not undefined, then
            if let Some(splitter) = splitter {
                // i. Return ? Call(splitter, separator, « O, limit »).
                return call_function(
                    agent,
                    splitter.unbind(),
                    scoped_separator.get(agent),
                    Some(ArgumentsList::from_mut_slice(&mut [
                        o.get(agent),
                        limit.get(agent),
                    ])),
                    gc,
                );
            }
        }

        // 3. Let S be ? ToString(O).
        let s = to_string(agent, o.get(agent), gc.reborrow())
            .unbind()?
            .bind(gc.nogc());
        let scoped_s = s.scope(agent, gc.nogc());

        let limit = limit.take(agent).bind(gc.nogc());
        let lim = match limit {
            // 4. If limit is undefined, lim is 2**32 - 1.
            Value::Undefined => u32::MAX,
            // else let lim be ℝ(? ToUint32(limit)).
            // Note: Fast path for integer parameter.
            Value::Integer(value) => value.into_i64() as u32,
            _ => to_uint32(agent, limit.unbind(), gc.reborrow()).unbind()?,
        };

        // 5. Let R be ? ToString(separator).
        let r = to_string(agent, scoped_separator.get(agent), gc.reborrow()).unbind()?;
        let gc = gc.into_nogc();
        let separator = scoped_separator.take(agent).bind(gc);
        let s = scoped_s.get(agent).bind(gc);
        let r = r.bind(gc);

        // 6. If lim is zero, return an empty array
        if lim == 0 {
            return Ok(create_array_from_list(agent, &[], gc).into());
        }

        // 7. If separator is undefined, return an array with the whole string
        if separator.is_undefined() {
            return Ok(create_array_from_list(agent, &[s.into()], gc).into());
        }

        // 8. Let separatorLength be the length of R.
        let separator_length = r.utf16_len_(agent);

        // 9. If separatorLength = 0, then
        if separator_length == 0 {
            // a. Let strLen be the length of S.
            // b. Let outLen be the result of clamping lim between 0 and strLen.
            // c. Let head be the substring of S from 0 to outLen.
            // d. Let codeUnits be a List consisting of the sequence of code
            //    units that are the elements of head.
            // e. Return CreateArrayFromList(codeUnits).
            let results: Vec<Value> = s
                .as_wtf8_(agent)
                .to_ill_formed_utf16()
                .take(lim as usize)
                .map(|code_unit| String::from(CodePoint::from_u16(code_unit)).into())
                .collect();
            let results = Array::from_slice(agent, results.as_slice(), gc);
            return Ok(results.into());
        }

        // 10. If S is the empty String, return CreateArrayFromList(« S »).
        let s = scoped_s.get(agent).bind(gc);
        if s.is_empty_string() {
            let list: [Value; 1] = [s.unbind().into()];
            return Ok(create_array_from_list(agent, &list, gc).into());
        }

        if String::searchable_as_bytes(r.as_wtf8_(agent)) {
            // Steps 11 to 17 on the WTF-8 bytes: each match of R starts and
            // ends at a code point boundary, so the substrings between them
            // are byte ranges.
            let limit = lim as usize;
            let ranges = {
                let haystack = s.as_bytes_(agent);
                let needle = r.as_bytes_(agent);
                let searcher = crate::ecmascript::search::Searcher::new(needle);
                let mut ranges = Vec::new();
                let mut start = 0;
                let mut from = 0;
                while let Some(found) = searcher.find_from(haystack, from) {
                    ranges.push((start, found));
                    if ranges.len() == limit {
                        break;
                    }
                    start = found + needle.len();
                    from = found + needle.len().max(1);
                }
                if ranges.len() < limit {
                    ranges.push((start, haystack.len()));
                }
                ranges
            };
            let results: Vec<Value> = ranges
                .into_iter()
                .map(|(start, end)| s.wtf8_substring_(agent, start, end, gc).into())
                .collect();
            return Ok(Array::from_slice(agent, results.as_slice(), gc).into());
        }
        // 11. Let substrings be a new empty List.
        let mut results: Vec<Value> = Vec::new();
        // 12. Let i be 0.
        let mut i = 0;
        // 13. Let j be StringIndexOf(S, R, 0).
        let mut j = s.index_of_(agent, r, 0);
        // 14. Repeat, while j is not not-found,
        while let Some(found) = j {
            // a. Let T be the substring of S from i to j.
            // b. Append T to substrings.
            results.push(s.utf16_substring(agent, i, found, gc).into());
            // c. If the number of elements in substrings is lim, return
            //    CreateArrayFromList(substrings).
            if results.len() == lim as usize {
                return Ok(Array::from_slice(agent, results.as_slice(), gc).into());
            }
            // d. Set i to j + separatorLength.
            i = found + separator_length;
            // e. Set j to StringIndexOf(S, R, i).
            j = s.index_of_(agent, r, i);
        }
        // 15. Let T be the substring of S from i.
        // 16. Append T to substrings.
        let len = s.utf16_len_(agent);
        results.push(s.utf16_substring(agent, i, len, gc).into());
        // 17. Return CreateArrayFromList(substrings).
        let results = Array::from_slice(agent, results.as_slice(), gc);
        Ok(results.into())
    }

    /// ### [22.1.3.24 String.prototype.startsWith ( searchString \[ , position \] )](https://tc39.es/ecma262/#sec-string.prototype.startswith)
    ///
    /// > NOTE 1: This method returns **true** if the sequence of code units of
    /// > _searchString_ converted to a String is the same as the corresponding
    /// > code units of this object (converted to a String) starting at index
    /// > position. Otherwise it returns **false**.
    ///
    /// > NOTE 2: Throwing an exception if the first argument is a RegExp is
    /// > specified in order to allow future editions to define extensions that
    /// > allow such argument values.
    ///
    /// > NOTE 3: This method is intentionally generic; it does not require
    /// > that its **this** value be a String object. Therefore, it can be
    /// > transferred to other kinds of objects for use as a method.
    fn starts_with<'gc>(
        agent: &mut Agent,
        this_value: Value,
        args: ArgumentsList,
        mut gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        let nogc = gc.nogc();
        let this_value = this_value.bind(nogc);
        let search_string = args.get(0).bind(nogc);
        let position = args.get(1).bind(nogc);

        let position_option = if position.is_undefined() {
            Some(0)
        } else if let Value::Integer(position) = position {
            Some(usize_from_i64(position.into_i64().max(0)))
        } else {
            None
        };

        let (s, search_str, start) = if let (Ok(s), Ok(search_string), Some(position)) = (
            String::try_from(this_value),
            String::try_from(search_string),
            position_option,
        ) {
            (s, search_string, position)
        } else {
            let search_string = search_string.scope(agent, nogc);
            let position = position.scope(agent, nogc);

            // 1. Let O be ? RequireObjectCoercible(this value).
            let o = require_object_coercible(agent, this_value, nogc)
                .unbind()?
                .bind(nogc);
            // 2. Let S be ? ToString(O).
            let s = to_string(agent, o.unbind(), gc.reborrow())
                .unbind()?
                .scope(agent, gc.nogc());

            // 3. Let isRegExp be ? IsRegExp(searchString).
            // 4. If isRegExp is true, throw a TypeError exception.
            if is_reg_exp(agent, search_string.get(agent), gc.reborrow()).unbind()? {
                return Err(agent.throw_exception_with_static_message(
                    ExceptionType::TypeError,
                    "searchString is RegExp",
                    gc.into_nogc(),
                ));
            }

            // 5. Let searchStr be ? ToString(searchString).
            let search_str = to_string(agent, search_string.get(agent), gc.reborrow())
                .unbind()?
                .scope(agent, gc.nogc());

            // 6. Let len be the length of S.
            // 7. If position is undefined, let pos be 0; else let pos be
            //    ? ToIntegerOrInfinity(endPosition).
            // 8. Let start be the result of clamping pos between 0 and len.
            let position = position.get(agent);
            let start = if position.is_undefined() {
                0
            } else {
                usize_from_i64(
                    to_integer_or_infinity(agent, position, gc.reborrow())
                        .unbind()?
                        .bind(gc.nogc())
                        .into_i64()
                        .max(0),
                )
            };

            (
                s.get(agent).bind(gc.nogc()),
                search_str.get(agent).bind(gc.nogc()),
                start,
            )
        };

        Ok(Self::starts_with_at(agent, s, search_str, start).into())
    }

    /// ### [22.1.3.25 String.prototype.substring ( start, end )](https://tc39.es/ecma262/#sec-string.prototype.substring)
    ///
    /// > NOTE: This method is intentionally generic; it does not require that
    /// > its this value be a String object. Therefore, it can be transferred
    /// > to other kinds of objects for use as a method.
    fn substring<'gc>(
        agent: &mut Agent,
        this_value: Value,
        args: ArgumentsList,
        mut gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        let nogc = gc.nogc();
        let this_value = this_value.bind(nogc);
        let start = args.get(0).scope(agent, nogc);
        let end = args.get(1).scope(agent, nogc);
        let mut s = if let Ok(s) = String::try_from(this_value) {
            s.bind(nogc)
        } else {
            // 1. Let O be ? RequireObjectCoercible(this value).
            let o = require_object_coercible(agent, this_value, nogc)
                .unbind()?
                .bind(nogc);
            // 2. Let S be ? ToString(O).
            to_string(agent, o.unbind(), gc.reborrow())
                .unbind()?
                .bind(gc.nogc())
        };

        let mut scoped_s = None;

        // 3. Let len be the length of S.
        // 4. Let intStart be ? ToIntegerOrInfinity(start).
        let start = start.take(agent).bind(gc.nogc());
        let int_start = if let Some(int_start) =
            try_result_into_js(try_to_integer_or_infinity(agent, start, gc.nogc())).unbind()?
        {
            int_start
        } else {
            let local_scoped_s = s.scope(agent, gc.nogc());
            let int_start =
                to_integer_or_infinity(agent, start.unbind(), gc.reborrow()).unbind()?;
            s = local_scoped_s.get(agent).bind(gc.nogc());
            scoped_s = Some(local_scoped_s);
            int_start
        };
        // 5. If end is undefined, let intEnd be len; else let intEnd be ? ToIntegerOrInfinity(end).
        let end = end.get(agent).bind(gc.nogc());
        let int_end = if end.is_undefined() {
            None
        } else if let Some(int_end) =
            try_result_into_js(try_to_integer_or_infinity(agent, end, gc.nogc())).unbind()?
        {
            Some(int_end)
        } else {
            let local_scoped_s = scoped_s.unwrap_or_else(|| s.scope(agent, gc.nogc()));
            let int_end = to_integer_or_infinity(agent, end.unbind(), gc.reborrow()).unbind()?;
            s = local_scoped_s.get(agent).bind(gc.nogc());
            Some(int_end)
        };

        let s = s.unbind();
        let gc = gc.into_nogc();
        let (start, end) = (int_start.into_i64(), int_end.map(|end| end.into_i64()));
        Ok(Self::substring_of(agent, s.bind(gc), start, end, gc).into())
    }

    /// ### [22.1.3.26 String.prototype.toLocaleLowerCase ( \[ reserved1 \[ , reserved2 \] \] )](https://tc39.es/ecma262/#sec-string.prototype.tolocalelowercase)
    fn to_locale_lower_case<'gc>(
        agent: &mut Agent,
        this_value: Value,
        _: ArgumentsList,
        mut gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        // 1. Let O be ? RequireObjectCoercible(this value).
        let o: Value = require_object_coercible(agent, this_value, gc.nogc())
            .unbind()?
            .bind(gc.nogc());
        // 2. Let S be ? ToString(O).
        let s = to_string(agent, o.unbind(), gc.reborrow())
            .unbind()?
            .bind(gc.nogc());

        // 3. Let sText be [StringToCodePoints](https://tc39.es/ecma262/#sec-stringtocodepoints)(S).
        // 4. Let lowerText be toLowercase(sText), according to the Unicode Default Case Conversion algorithm.
        // 5. Let L be [CodePointsToString](https://tc39.es/ecma262/#sec-codepointstostring)(lowerText).
        // 6. Return L.
        let lower_case_string: std::string::String = s.to_string_lossy_(agent).to_lowercase();
        Ok(String::from_string(agent, lower_case_string, gc.into_nogc()).into())
    }

    /// ### [22.1.3.27 String.prototype.toLocaleUpperCase ( \[ reserved1 \[ , reserved2 \] \] )](https://tc39.es/ecma262/#sec-string.prototype.tolocaleuppercase)
    fn to_locale_upper_case<'gc>(
        agent: &mut Agent,
        this_value: Value,
        _: ArgumentsList,
        mut gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        // 1. Let O be ? RequireObjectCoercible(this value).
        let o = require_object_coercible(agent, this_value, gc.nogc())
            .unbind()?
            .bind(gc.nogc());
        // 2. Let S be ? ToString(O).
        let s = to_string(agent, o.unbind(), gc.reborrow())
            .unbind()?
            .bind(gc.nogc());

        // 3. Let sText be [StringToCodePoints](https://tc39.es/ecma262/#sec-stringtocodepoints)(S).
        // 4. Let upperText be toUppercase(sText), according to the Unicode Default Case Conversion algorithm.
        // 5. Let L be [CodePointsToString](https://tc39.es/ecma262/#sec-codepointstostring)(upperText).
        // 6. Return L.
        let upper_case_string = s.to_string_lossy_(agent).to_uppercase();
        Ok(String::from_string(agent, upper_case_string, gc.into_nogc()).into())
    }

    /// ### [22.1.3.28 String.prototype.toLowerCase ( )](https://tc39.es/ecma262/#sec-string.prototype.tolowercase)
    ///
    /// The implementation might not reflect the specification.
    ///
    /// > NOTE: This method is intentionally generic; it does not require that
    /// > its this value be a String object. Therefore, it can be transferred
    /// > to other kinds of objects for use as a method.
    fn to_lower_case<'gc>(
        agent: &mut Agent,
        this_value: Value,
        _: ArgumentsList,
        mut gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        // 1. Let O be ? RequireObjectCoercible(this value).
        let o = require_object_coercible(agent, this_value, gc.nogc())
            .unbind()?
            .bind(gc.nogc());
        // 2. Let S be ? ToString(O).
        let s = to_string(agent, o.unbind(), gc.reborrow())
            .unbind()?
            .bind(gc.nogc());

        // 3. Let sText be [StringToCodePoints](https://tc39.es/ecma262/#sec-stringtocodepoints)(S).
        // 4. Let lowerText be toLowercase(sText), according to the Unicode Default Case Conversion algorithm.
        // 5. Let L be [CodePointsToString](https://tc39.es/ecma262/#sec-codepointstostring)(lowerText).
        // 6. Return L.
        let lower_case_string = s.to_string_lossy_(agent).to_lowercase();
        Ok(String::from_string(agent, lower_case_string, gc.into_nogc()).into())
    }

    /// ### [22.1.3.30 String.prototype.toUpperCase ( )](https://tc39.es/ecma262/#sec-string.prototype.touppercase)
    ///
    /// The implementation might not reflect the specification.
    ///
    /// > NOTE: This method is intentionally generic; it does not require that
    /// > its this value be a String object. Therefore, it can be transferred
    /// > to other kinds of objects for use as a method.
    fn to_upper_case<'gc>(
        agent: &mut Agent,
        this_value: Value,
        _: ArgumentsList,
        mut gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        // 1. Let O be ? RequireObjectCoercible(this value).
        let o = require_object_coercible(agent, this_value, gc.nogc())
            .unbind()?
            .bind(gc.nogc());
        // 2. Let S be ? ToString(O).
        let s = to_string(agent, o.unbind(), gc.reborrow())
            .unbind()?
            .bind(gc.nogc());

        // 3. Let sText be [StringToCodePoints](https://tc39.es/ecma262/#sec-stringtocodepoints)(S).
        // 4. Let upperText be toUppercase(sText), according to the Unicode Default Case Conversion algorithm.
        // 5. Let L be [CodePointsToString](https://tc39.es/ecma262/#sec-codepointstostring)(upperText).
        // 6. Return L.
        let upper_case_string = s.to_string_lossy_(agent).to_uppercase();
        Ok(String::from_string(agent, upper_case_string, gc.into_nogc()).into())
    }

    /// ### [22.1.3.31 String.prototype.toWellFormed ( )](https://tc39.es/ecma262/#sec-string.prototype.towellformed)
    ///
    /// This method returns a String representation of this object with all
    /// leading surrogates and trailing surrogates that are not part of a
    /// surrogate pair replaced with U+FFFD (REPLACEMENT CHARACTER).
    fn to_well_formed<'gc>(
        agent: &mut Agent,
        this_value: Value,
        _: ArgumentsList,
        mut gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        // 1. Let O be ? RequireObjectCoercible(this value).
        let o = require_object_coercible(agent, this_value, gc.nogc())
            .unbind()?
            .bind(gc.nogc());
        // 2. Let S be ? ToString(O).
        let s = to_string(agent, o.unbind(), gc.reborrow())
            .unbind()?
            .bind(gc.nogc());

        // 3. Let strLen be the length of S.
        // 4. Let k be 0.
        // 5. Let result be the empty String.
        // 6. Repeat, while k < strLen,
        //     a. Let cp be CodePointAt(S, k).
        //     b. If cp.[[IsUnpairedSurrogate]] is true, then
        //         i. Set result to the string-concatenation of result and 0xFFFD (REPLACEMENT CHARACTER).
        //     c. Else,
        //         i. Set result to the string-concatenation of result and UTF16EncodeCodePoint(cp.[[CodePoint]]).
        //     d. Set k to k + cp.[[CodeUnitCount]].
        // 7. Return result.

        match s.to_string_lossy_(agent) {
            // String is already well-formed UTF-8.
            std::borrow::Cow::Borrowed(_) => Ok(s.unbind().into()),
            std::borrow::Cow::Owned(string) => {
                // String was ill-formed UTF-8 and a well-formed copy was created.
                Ok(String::from_string(agent, string, gc.into_nogc()).into())
            }
        }
    }

    /// ### [22.1.3.32 String.prototype.trim ( )](https://tc39.es/ecma262/#sec-string.prototype.trim)
    ///
    /// This method interprets a String value as a sequence of UTF-16 encoded
    /// code points, as described in 6.1.4.
    ///
    /// > NOTE: This method is intentionally generic; it does not require that
    /// > its this value be a String object. Therefore, it can be transferred
    /// > to other kinds of objects for use as a method.
    fn trim<'gc>(
        agent: &mut Agent,
        this_value: Value,
        _: ArgumentsList,
        gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        // 1. Let S be the this value.
        // 2. Return ? TrimString(S, start+end).
        Self::trim_string(agent, this_value, TrimWhere::StartAndEnd, gc)
    }

    /// ### [22.1.3.32.1 TrimString ( string, where )](https://tc39.es/ecma262/#sec-trimstring)
    fn trim_string<'gc>(
        agent: &mut Agent,
        value: Value,
        trim_where: TrimWhere,
        mut gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        // 1. Let str be ? RequireObjectCoercible(string).
        let str = require_object_coercible(agent, value, gc.nogc())
            .unbind()?
            .bind(gc.nogc());

        // 2. Let S be ? ToString(str)
        let s = to_string(agent, str.unbind(), gc.reborrow()).unbind()?;
        let gc = gc.into_nogc();
        let s = s.bind(gc);

        let s_str = s.to_string_lossy_(agent);

        let t = match trim_where {
            // 3. If where is start, then
            //   a. Let T be the String value that is a copy of S with leading white space removed.
            TrimWhere::Start => s_str.trim_start_matches(is_trimmable_whitespace),
            // 4. Else if where is end, then
            //   a. Let T be the String value that is a copy of S with trailing white space removed.
            TrimWhere::End => s_str.trim_end_matches(is_trimmable_whitespace),
            // 5. Else,
            //   a. Assert: where is start+end.
            //   b. Let T be the String value that is a copy of S with both leading and trailing white space removed.
            TrimWhere::StartAndEnd => s_str.trim_matches(is_trimmable_whitespace),
        };

        if t == s_str {
            // No need to allocate a String if the string was not trimmed
            Ok(s.into())
        } else {
            let t = String::from_string(agent, t.to_string(), gc);
            Ok(t.into())
        }
    }

    /// ### [22.1.3.33 String.prototype.trimEnd ( )](https://tc39.es/ecma262/#sec-string.prototype.trimend)
    ///
    /// This method interprets a String value as a sequence of UTF-16 encoded
    /// code points, as described in 6.1.4.
    ///
    /// > NOTE: This method is intentionally generic; it does not require that
    /// > its this value be a String object. Therefore, it can be transferred
    /// > to other kinds of objects for use as a method.
    fn trim_end<'gc>(
        agent: &mut Agent,
        this_value: Value,
        _: ArgumentsList,
        gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        // 1. Let S be the this value.
        // 2. Return ? TrimString(S, end).
        Self::trim_string(agent, this_value, TrimWhere::End, gc)
    }

    /// ### [22.1.3.34 String.prototype.trimStart ( )](https://tc39.es/ecma262/#sec-string.prototype.trimstart)
    ///
    /// This method interprets a String value as a sequence of UTF-16 encoded
    /// code points, as described in 6.1.4.
    ///
    /// > NOTE: This method is intentionally generic; it does not require that
    /// > its this value be a String object. Therefore, it can be transferred
    /// > to other kinds of objects for use as a method.
    fn trim_start<'gc>(
        agent: &mut Agent,
        this_value: Value,
        _: ArgumentsList,
        gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        // 1. Let S be the this value.
        // 2. Return ? TrimString(S, start).
        Self::trim_string(agent, this_value, TrimWhere::Start, gc)
    }

    /// ### [22.1.3.29 String.prototype.toString ( )](https://tc39.es/ecma262/#sec-string.prototype.tostring)
    /// ### [22.1.3.35 String.prototype.valueOf ( )](https://tc39.es/ecma262/#sec-string.prototype.valueof)
    ///
    /// > NOTE: `String.prototype.toString` and `String.prototype.valueOf` are
    /// > different functions but have the exact same steps.
    fn value_of<'gc>(
        agent: &mut Agent,
        this_value: Value,
        _: ArgumentsList,
        gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        // 1. Return ? ThisStringValue(this value).
        this_string_value(agent, this_value, gc.into_nogc()).map(|string| string.into())
    }

    /// ### [22.1.3.36 String.prototype \[ %Symbol.iterator% \] ( )](https://tc39.es/ecma262/#sec-string.prototype-%symbol.iterator%)
    ///
    /// This method returns an iterator object that iterates over the code
    /// points of a String value, returning each code point as a String value.
    fn iterator<'gc>(
        agent: &mut Agent,
        this_value: Value,
        _: ArgumentsList,
        mut gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        let nogc = gc.nogc();
        let this_value = this_value.bind(nogc);
        // 1. Let O be ? RequireObjectCoercible(this value).
        let o = require_object_coercible(agent, this_value, nogc)
            .unbind()?
            .bind(nogc);
        // 2. Let s be ? ToString(O).
        let s = to_string(agent, o.unbind(), gc.reborrow())
            .unbind()?
            .bind(gc.nogc());
        // d. Return undefined.
        // 4. Return CreateIteratorFromClosure(closure, "%StringIteratorPrototype%", %StringIteratorPrototype%).
        Ok(StringIterator::create(agent, s.unbind(), gc.into_nogc()).into())
    }

    /// ### [B.2.2.1 String.prototype.substr ( start, length )](https://tc39.es/ecma262/#sec-string.prototype.substr)
    ///
    /// This method returns a substring of the result of converting the this
    /// value to a String, starting from index start and running for length
    /// code units (or through the end of the String if length is undefined).
    /// If start is negative, it is treated as sourceLength + start where
    /// sourceLength is the length of the String. The result is a String value,
    /// not a String object.
    #[cfg(feature = "annex-b-string")]
    fn substr<'gc>(
        agent: &mut Agent,
        this_value: Value,
        args: ArgumentsList,
        mut gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        let nogc = gc.nogc();
        let this_value = this_value.bind(nogc);
        let start = args.get(0).scope(agent, nogc);
        let length = args.get(1).scope(agent, nogc);

        let s = if let Ok(s) = String::try_from(this_value) {
            s
        } else {
            // 1. Let O be ? RequireObjectCoercible(this value).
            let o = require_object_coercible(agent, this_value, nogc)
                .unbind()?
                .bind(nogc);
            // 2. Let S be ? ToString(O).
            to_string(agent, o.unbind(), gc.reborrow())
                .unbind()?
                .bind(gc.nogc())
        };
        let scoped_s = s.scope(agent, gc.nogc());

        // 3. Let size be the length of S.
        let size = s.utf16_len_(agent) as i64;

        // 4. Let intStart be ? ToIntegerOrInfinity(start).
        let int_start = to_integer_or_infinity(agent, start.get(agent), gc.reborrow()).unbind()?;

        // 5. If intStart = -∞, set intStart to 0.
        let int_start = if int_start.is_neg_infinity() {
            0
        } else if int_start.is_negative() {
            // 6. Else if intStart < 0, set intStart to max(size + intStart, 0).
            (int_start.into_i64() + size).max(0)
        } else {
            // 7. Else, set intStart to min(intStart, size).
            int_start.into_i64().min(size)
        };

        // 8. If length is undefined, let intLength be size; otherwise let intLength be ? ToIntegerOrInfinity(length).
        let int_length = if length.get(agent).is_undefined() {
            size
        } else {
            to_integer_or_infinity(agent, length.get(agent), gc.reborrow())
                .unbind()?
                .into_i64()
        };

        // 9. Set intLength to the result of clamping intLength between 0 and size.
        let int_length = int_length.clamp(0, size);

        // 10. Let intEnd be min(intStart + intLength, size).
        let int_end = (int_start + int_length).min(size);

        // 11. Return the substring of S from intStart to intEnd.
        let gc = gc.into_nogc();
        let s = scoped_s.get(agent).bind(gc);
        Ok(s.utf16_substring(
            agent,
            usize_from_i64(int_start),
            usize_from_i64(int_end),
            gc,
        )
        .into())
    }

    /// ### [B.2.2.2 String.prototype.anchor ( name )](https://tc39.es/ecma262/#sec-string.prototype.anchor)
    #[cfg(feature = "annex-b-string")]
    fn anchor<'gc>(
        agent: &mut Agent,
        this_value: Value,
        args: ArgumentsList,
        gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        let name = args.get(0).bind(gc.nogc());

        // 1. Let S be the this value.
        // 2. Return ? CreateHTML(S, "a", "name", name).
        create_html(agent, this_value, "a", Some(("name", name.unbind())), gc).map(Value::from)
    }

    /// ### [B.2.2.3 String.prototype.big ( )](https://tc39.es/ecma262/#sec-string.prototype.big)
    #[cfg(feature = "annex-b-string")]
    fn big<'gc>(
        agent: &mut Agent,
        this_value: Value,
        _: ArgumentsList,
        gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        // 1. Let S be the this value.
        // 2. Return ? CreateHTML(S, "big", "", "").
        create_html(agent, this_value, "big", None, gc).map(Value::from)
    }

    /// ### [B.2.2.4 String.prototype.blink ( )](https://tc39.es/ecma262/#sec-string.prototype.blink)
    #[cfg(feature = "annex-b-string")]
    fn blink<'gc>(
        agent: &mut Agent,
        this_value: Value,
        _: ArgumentsList,
        gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        // 1. Let S be the this value.
        // 2. Return ? CreateHTML(S, "blink", "", "").
        create_html(agent, this_value, "blink", None, gc).map(Value::from)
    }

    /// ### [B.2.2.5 String.prototype.bold ( )](https://tc39.es/ecma262/#sec-string.prototype.bold)
    #[cfg(feature = "annex-b-string")]
    fn bold<'gc>(
        agent: &mut Agent,
        this_value: Value,
        _: ArgumentsList,
        gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        // 1. Let S be the this value.
        // 2. Return ? CreateHTML(S, "b", "", "").
        create_html(agent, this_value, "b", None, gc).map(Value::from)
    }

    /// ### [B.2.2.6 String.prototype.fixed ( )](https://tc39.es/ecma262/#sec-string.prototype.fixed)
    #[cfg(feature = "annex-b-string")]
    fn fixed<'gc>(
        agent: &mut Agent,
        this_value: Value,
        _: ArgumentsList,
        gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        // 1. Let S be the this value.
        // 2. Return ? CreateHTML(S, "tt", "", "").
        create_html(agent, this_value, "tt", None, gc).map(Value::from)
    }

    /// ### [B.2.2.7 String.prototype.fontcolor ( colour )](https://tc39.es/ecma262/#sec-string.prototype.fontcolor)
    #[cfg(feature = "annex-b-string")]
    fn fontcolor<'gc>(
        agent: &mut Agent,
        this_value: Value,
        args: ArgumentsList,
        gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        let colour = args.get(0).bind(gc.nogc());

        // 1. Let S be the this value.
        // 2. Return ? CreateHTML(S, "font", "colour", colour).
        create_html(
            agent,
            this_value,
            "font",
            Some(("colour", colour.unbind())),
            gc,
        )
        .map(Value::from)
    }

    /// ### [B.2.2.8 String.prototype.fontsize ( size )](https://tc39.es/ecma262/#sec-string.prototype.fontsize)
    #[cfg(feature = "annex-b-string")]
    fn fontsize<'gc>(
        agent: &mut Agent,
        this_value: Value,
        args: ArgumentsList,
        gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        let size = args.get(0).bind(gc.nogc());

        // 1. Let S be the this value.
        // 2. Return ? CreateHTML(S, "font", "size", size).
        create_html(agent, this_value, "font", Some(("size", size.unbind())), gc).map(Value::from)
    }

    /// ### [B.2.2.9 String.prototype.italics ( )](https://tc39.es/ecma262/#sec-string.prototype.italics)
    #[cfg(feature = "annex-b-string")]
    fn italics<'gc>(
        agent: &mut Agent,
        this_value: Value,
        _: ArgumentsList,
        gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        // 1. Let S be the this value.
        // 2. Return ? CreateHTML(S, "tt", "", "").
        create_html(agent, this_value, "i", None, gc).map(Value::from)
    }

    /// ### [B.2.2.10 String.prototype.link ( url )](https://tc39.es/ecma262/#sec-string.prototype.link)
    #[cfg(feature = "annex-b-string")]
    fn link<'gc>(
        agent: &mut Agent,
        this_value: Value,
        args: ArgumentsList,
        gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        let url = args.get(0).bind(gc.nogc());

        // 1. Let S be the this value.
        // 2. Return ? CreateHTML(S, "a", "href", url).
        create_html(agent, this_value, "a", Some(("href", url.unbind())), gc).map(Value::from)
    }

    /// ### [B.2.2.11 String.prototype.small ( )](https://tc39.es/ecma262/#sec-string.prototype.small)
    #[cfg(feature = "annex-b-string")]
    fn small<'gc>(
        agent: &mut Agent,
        this_value: Value,
        _: ArgumentsList,
        gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        // 1. Let S be the this value.
        // 2. Return ? CreateHTML(S, "small", "", "").
        create_html(agent, this_value, "small", None, gc).map(Value::from)
    }

    /// ### [B.2.2.12 String.prototype.strike ( )](https://tc39.es/ecma262/#sec-string.prototype.strike)
    #[cfg(feature = "annex-b-string")]
    fn strike<'gc>(
        agent: &mut Agent,
        this_value: Value,
        _: ArgumentsList,
        gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        // 1. Let S be the this value.
        // 2. Return ? CreateHTML(S, "strike", "", "").
        create_html(agent, this_value, "strike", None, gc).map(Value::from)
    }

    /// ### [B.2.2.13 String.prototype.sub ( )](https://tc39.es/ecma262/#sec-string.prototype.sub)
    #[cfg(feature = "annex-b-string")]
    fn sub<'gc>(
        agent: &mut Agent,
        this_value: Value,
        _: ArgumentsList,
        gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        // 1. Let S be the this value.
        // 2. Return ? CreateHTML(S, "sub", "", "").
        create_html(agent, this_value, "sub", None, gc).map(Value::from)
    }

    /// ### [B.2.2.14 String.prototype.sup ( )](https://tc39.es/ecma262/#sec-string.prototype.sup)
    #[cfg(feature = "annex-b-string")]
    fn sup<'gc>(
        agent: &mut Agent,
        this_value: Value,
        _: ArgumentsList,
        gc: GcScope<'gc, '_>,
    ) -> JsResult<'gc, Value<'gc>> {
        // 1. Let S be the this value.
        // 2. Return ? CreateHTML(S, "sup", "", "").
        create_html(agent, this_value, "sup", None, gc).map(Value::from)
    }

    pub(crate) fn create_intrinsic(agent: &mut Agent, realm: Realm<'static>) {
        let intrinsics = agent.get_realm_record_by_id(realm).intrinsics();
        let object_prototype = intrinsics.object_prototype();
        let this = intrinsics.string_prototype();
        let this_base_object = intrinsics.string_prototype_backing_object();
        let string_constructor = intrinsics.string();
        #[cfg(feature = "annex-b-string")]
        let prototype_trim_start = intrinsics.string_prototype_trim_start();
        #[cfg(feature = "annex-b-string")]
        let prototype_trim_end = intrinsics.string_prototype_trim_end();

        let regexp_property_count = if cfg!(feature = "regexp") { 3 } else { 0 };
        let annex_b_property_count = if cfg!(feature = "regexp") { 16 } else { 0 };

        let builder = OrdinaryObjectBuilder::new_intrinsic_object(agent, realm, this_base_object)
            .with_property_capacity(33 + regexp_property_count + annex_b_property_count)
            .with_prototype(object_prototype)
            .with_builtin_function_property::<StringPrototypeGetAt>()
            .with_builtin_function_property::<StringPrototypeCharAt>()
            .with_builtin_function_property::<StringPrototypeCharCodeAt>()
            .with_builtin_function_property::<StringPrototypeCodePointAt>()
            .with_builtin_function_property::<StringPrototypeConcat>()
            .with_constructor_property(string_constructor)
            .with_builtin_function_property::<StringPrototypeEndsWith>()
            .with_builtin_function_property::<StringPrototypeIncludes>()
            .with_builtin_function_property::<StringPrototypeIndexOf>()
            .with_builtin_function_property::<StringPrototypeIsWellFormed>()
            .with_builtin_function_property::<StringPrototypeLastIndexOf>()
            .with_builtin_function_property::<StringPrototypeLocaleCompare>();
        #[cfg(feature = "regexp")]
        let builder = builder
            .with_builtin_function_property::<StringPrototypeMatch>()
            .with_builtin_function_property::<StringPrototypeMatchAll>();
        let builder = builder
            .with_builtin_function_property::<StringPrototypeNormalize>()
            .with_builtin_function_property::<StringPrototypePadEnd>()
            .with_builtin_function_property::<StringPrototypePadStart>()
            .with_builtin_function_property::<StringPrototypeRepeat>()
            .with_builtin_function_property::<StringPrototypeReplace>()
            .with_builtin_function_property::<StringPrototypeReplaceAll>();

        #[cfg(feature = "regexp")]
        let builder = builder.with_builtin_function_property::<StringPrototypeSearch>();
        let builder = builder
            .with_builtin_function_property::<StringPrototypeSlice>()
            .with_builtin_function_property::<StringPrototypeSplit>()
            .with_builtin_function_property::<StringPrototypeStartsWith>()
            .with_builtin_function_property::<StringPrototypeSubstring>()
            .with_builtin_function_property::<StringPrototypeToLocaleLowerCase>()
            .with_builtin_function_property::<StringPrototypeToLocaleUpperCase>()
            .with_builtin_function_property::<StringPrototypeToLowerCase>()
            .with_builtin_function_property::<StringPrototypeToString>()
            .with_builtin_function_property::<StringPrototypeToUpperCase>()
            .with_builtin_function_property::<StringPrototypeToWellFormed>()
            .with_builtin_function_property::<StringPrototypeTrim>()
            .with_builtin_intrinsic_function_property::<StringPrototypeTrimEnd>()
            .with_builtin_intrinsic_function_property::<StringPrototypeTrimStart>()
            .with_builtin_function_property::<StringPrototypeValueOf>()
            .with_builtin_function_property::<StringPrototypeIterator>();

        #[cfg(feature = "annex-b-string")]
        let builder = builder
            .with_builtin_function_property::<StringPrototypeSubstr>()
            .with_builtin_function_property::<StringPrototypeAnchor>()
            .with_builtin_function_property::<StringPrototypeBig>()
            .with_builtin_function_property::<StringPrototypeBlink>()
            .with_builtin_function_property::<StringPrototypeBold>()
            .with_builtin_function_property::<StringPrototypeFixed>()
            .with_builtin_function_property::<StringPrototypeFontcolor>()
            .with_builtin_function_property::<StringPrototypeFontsize>()
            .with_builtin_function_property::<StringPrototypeItalics>()
            .with_builtin_function_property::<StringPrototypeLink>()
            .with_builtin_function_property::<StringPrototypeSmall>()
            .with_builtin_function_property::<StringPrototypeStrike>()
            .with_builtin_function_property::<StringPrototypeSub>()
            .with_builtin_function_property::<StringPrototypeSup>()
            .with_property(|builder| {
                builder
                    .with_key(BUILTIN_STRING_MEMORY.trimLeft.to_property_key())
                    .with_value(prototype_trim_start.into())
                    .with_enumerable(false)
                    .with_configurable(true)
                    .build()
            })
            .with_property(|builder| {
                builder
                    .with_key(BUILTIN_STRING_MEMORY.trimRight.to_property_key())
                    .with_value(prototype_trim_end.into())
                    .with_enumerable(false)
                    .with_configurable(true)
                    .build()
            });

        builder.build();

        let slot = agent
            .heap
            .primitive_objects
            .get_mut(this.get_index())
            .unwrap();
        *slot = PrimitiveObjectRecord {
            object_index: Some(this_base_object),
            data: PrimitiveObjectData::SmallString(SmallString::EMPTY),
        };
    }
}

/// ### [22.1.3.17.1 StringPaddingBuiltinsImpl ( O, maxLength, fillString, placement )](https://tc39.es/ecma262/#sec-stringpaddingbuiltinsimpl)
///
/// The abstract operation StringPaddingBuiltinsImpl takes arguments O (an
/// ECMAScript language value), maxLength (an ECMAScript language value),
/// fillString (an ECMAScript language value), and placement (start or end)
/// and returns either a normal completion containing a String or a throw
/// completion.
fn string_padding_builtins_impl<'gc>(
    agent: &mut Agent,
    o: Value,
    max_length: Value,
    fill_string: Value,
    placement_start: bool,
    mut gc: GcScope<'gc, '_>,
) -> JsResult<'gc, Value<'gc>> {
    let nogc = gc.nogc();
    let o = o.bind(nogc);
    let mut max_length = max_length.bind(nogc);
    let mut fill_string = fill_string.bind(nogc);
    let mut scoped_fill_string = None;
    // 1. Let S be ? ToString(O).
    let mut s = if let Some(s) = try_result_into_js(try_to_string(agent, o, nogc))
        .unbind()?
        .bind(gc.nogc())
    {
        s
    } else {
        scoped_fill_string = Some(fill_string.scope(agent, nogc));
        let scoped_max_length = max_length.scope(agent, nogc);
        let s = to_string(agent, o.unbind(), gc.reborrow())
            .unbind()?
            .bind(gc.nogc());
        max_length = scoped_max_length.take(agent).bind(gc.nogc());
        fill_string = scoped_fill_string
            .as_ref()
            .unwrap()
            .get(agent)
            .bind(gc.nogc());
        s
    };
    let mut scoped_s = None;

    // 2. Let intMaxLength be ℝ(? ToLength(maxLength)).
    let int_max_length = if let Some(int_max_length) =
        try_result_into_js(try_to_length(agent, max_length, gc.nogc()))
            .unbind()?
            .bind(gc.nogc())
    {
        int_max_length
    } else {
        scoped_s = Some(s.scope(agent, gc.nogc()));
        scoped_fill_string =
            scoped_fill_string.or_else(|| Some(fill_string.scope(agent, gc.nogc())));
        let int_max_length = to_length(agent, max_length.unbind(), gc.reborrow())
            .unbind()?
            .bind(gc.nogc());
        s = scoped_s.as_ref().unwrap().get(agent).bind(gc.nogc());
        fill_string = scoped_fill_string
            .as_ref()
            .unwrap()
            .get(agent)
            .bind(gc.nogc());
        int_max_length
    };

    // 3. Let stringLength be the length of S.
    let string_length = s.utf16_len_(agent) as i64;

    // 4. If intMaxLength ≤ stringLength, return S.
    if int_max_length <= string_length {
        return Ok(s.unbind().into());
    }

    // 5. If fillString is undefined, set fillString to the String value consisting solely of the code unit 0x0020 (SPACE).
    let fill_string = if fill_string.is_undefined() {
        BUILTIN_STRING_MEMORY.r#__
    } else if let Ok(fill_string) = String::try_from(fill_string) {
        fill_string
    } else {
        if scoped_s.is_none() {
            scoped_s = Some(s.scope(agent, gc.nogc()));
        }
        // 6. Else, set fillString to ? ToString(fillString).
        let result = to_string(agent, fill_string.unbind(), gc.reborrow())
            .unbind()?
            .bind(gc.nogc());
        s = scoped_s.unwrap().get(agent).bind(gc.nogc());
        result
    };

    let s = s.unbind();
    let fill_string = fill_string.unbind();
    let gc = gc.into_nogc();
    let s = s.bind(gc);
    let fill_string = fill_string.bind(gc);

    // 7. Return StringPad(S, intMaxLength, fillString, placement).
    string_pad(agent, s, int_max_length, fill_string, placement_start, gc)
}

/// ### [22.1.3.17.2 StringPad ( S, maxLength, fillString, placement )](https://tc39.es/ecma262/#sec-stringpad)
///
/// The abstract operation StringPad takes arguments S (a String),
/// maxLength (a non-negative integer), fillString (a String), and
/// placement (start or end) and returns a String.
fn string_pad<'gc>(
    agent: &mut Agent,
    s: String<'gc>,
    max_len: i64,
    fill_string: String<'gc>,
    placement_start: bool,
    gc: NoGcScope<'gc, '_>,
) -> JsResult<'gc, Value<'gc>> {
    // 1. Let stringLength be the length of S.
    let string_len = s.utf16_len_(agent) as i64;

    // 2. If maxLength ≤ stringLength, return S.
    if max_len <= string_len {
        return Ok(s.into());
    }

    // 3. If fillString is the empty String, return S.
    if fill_string.is_empty_string() {
        return Ok(s.into());
    }
    agent.check_string_length(usize::try_from(max_len).unwrap_or(usize::MAX), gc)?;

    // 4. Let fillLen be maxLength - stringLength.
    // Note: we checked that max_len > string_len above; this is always >0.
    let fill_len = usize_from_i64(max_len.wrapping_sub(string_len));

    let fill_string_len = fill_string.utf16_len_(agent);

    // 5. Let truncatedStringFiller be the String value consisting of repeated
    //    concatenations of fillString truncated to length fillLen.
    let fill_count = fill_len / fill_string_len;
    let overflow_len = fill_len % fill_string_len;
    let wtf8_index = fill_string
        .utf8_index_(agent, overflow_len)
        .unwrap_or(overflow_len * 3);
    // The filler's bytes, not its code units, are what the result takes.
    let bytes = fill_count
        .saturating_mul(fill_string.len_(agent))
        .saturating_add(s.len_(agent))
        .saturating_add(wtf8_index);
    agent.check_allocation(bytes, gc)?;
    let fill_buf = fill_string.as_wtf8_(agent);
    let mut buf = Wtf8Buf::with_capacity(bytes);

    // 6. If placement is start, return the string-concatenation of
    //    truncatedStringFiller and S.
    if !placement_start {
        buf.push_wtf8(s.as_wtf8_(agent));
    }
    if let Some(fill) = fill_buf.as_str() {
        // A filler with no surrogate joins with nothing, at its own seams
        // or at the String's: its bytes are appended as they are.
        for _ in 0..fill_count {
            buf.push_str(fill);
        }
    } else {
        for _ in 0..fill_count {
            buf.push_wtf8(fill_buf);
        }
    }
    if overflow_len > 0 {
        for cp in char::decode_utf16(fill_buf.to_ill_formed_utf16().take(overflow_len)) {
            match cp {
                Ok(char) => buf.push_char(char),
                Err(code) => buf.push(CodePoint::from_u16(code.unpaired_surrogate())),
            }
        }
    }
    // 7. Else, return the string-concatenation of S and truncatedStringFiller.
    if placement_start {
        buf.push_wtf8(s.as_wtf8_(agent));
    }

    Ok(String::from_wtf8_buf(agent, buf, gc).into())
}

/// ### [22.1.3.17.3 ToZeroPaddedDecimalString ( n, minLength )](https://tc39.es/ecma262/#sec-tozeropaddeddecimalstring)
///
/// The abstract operation ToZeroPaddedDecimalString takes arguments n
/// (a non-negative integer) and minLength (a non-negative integer) and returns
/// a String.
#[cfg(feature = "date")]
pub(crate) fn to_zero_padded_decimal_string(
    n: impl ToString,
    min_length: usize,
) -> std::string::String {
    // 1. Let S be the String representation of n, formatted as a decimal number.
    let s = n.to_string();
    // 2. Return StringPad(S, minLength, "0", start).
    format!("{s:0>min_length$}")
}

/// Steps 5 to the end of [22.1.3.19 String.prototype.replace](https://tc39.es/ecma262/#sec-string.prototype.replace)
/// (`all` false) and [22.1.3.20 String.prototype.replaceAll](https://tc39.es/ecma262/#sec-string.prototype.replaceall)
/// (`all` true) for a string searchValue.
fn replace_string_matches<'gc, 'scope>(
    agent: &mut Agent,
    string: Scoped<'scope, String>,
    search_string: Scoped<'scope, String>,
    replace_value: Scoped<'scope, Value>,
    all: bool,
    mut gc: GcScope<'gc, 'scope>,
) -> JsResult<'gc, Value<'gc>> {
    // 5. Let functionalReplace be IsCallable(replaceValue).
    let functional_replace = is_callable(replace_value.get(agent), gc.nogc())
        .map(|function| function.scope(agent, gc.nogc()));
    // 6. If functionalReplace is false, then
    let replace_template = if functional_replace.is_none() {
        // a. Set replaceValue to ? ToString(replaceValue).
        Some(
            to_string(agent, replace_value.get(agent), gc.reborrow())
                .unbind()?
                .scope(agent, gc.nogc()),
        )
    } else {
        None
    };
    // 7. Let searchLength be the length of searchString.
    let search_length = search_string.get(agent).utf16_len_(agent);
    // 8. Let advanceBy be max(1, searchLength).
    let advance_by = search_length.max(1);
    // 9. Let matchPositions be a new empty List.
    // 10. Let position be StringIndexOf(string, searchString, 0).
    // 11. Repeat, while position is not not-found,
    //     a. Append position to matchPositions.
    //     b. Set position to StringIndexOf(string, searchString, position + advanceBy).
    let mut match_positions = Vec::new();
    {
        let str = string.get(agent);
        let search = search_string.get(agent);
        let mut position = str.index_of_(agent, search, 0);
        while let Some(found) = position {
            agent.poll_interrupt(gc.nogc()).unbind()?;
            if match_positions.len() % 4096 == 4095 {
                agent
                    .check_heap_limit(
                        match_positions.len() * core::mem::size_of::<usize>(),
                        gc.nogc(),
                    )
                    .unbind()?;
            }
            match_positions.push(found);
            if !all {
                break;
            }
            position = str.index_of_(agent, search, found + advance_by);
        }
    }
    // String.prototype.replace, 9. If position is not-found, return string.
    if match_positions.is_empty() {
        return Ok(string.get(agent).bind(gc.into_nogc()).into());
    }
    // 12. Let endOfLastMatch be 0.
    let mut end_of_last_match = 0;
    // 13. Let result be the empty String.
    let mut result = Wtf8Buf::with_capacity(string.get(agent).len_(agent));
    // 14. For each element p of matchPositions, do
    for p in match_positions {
        let replacement = if let Some(functional_replace) = &functional_replace {
            // b. If functionalReplace is true, then
            //     i. Let replacement be ? ToString(? Call(replaceValue,
            //        undefined, « searchString, 𝔽(p), string »)).
            let replacement = call_function(
                agent,
                functional_replace.get(agent),
                Value::Undefined,
                Some(ArgumentsList::from_mut_slice(&mut [
                    search_string.get(agent).into(),
                    Number::try_from(p).unwrap().into(),
                    string.get(agent).into(),
                ])),
                gc.reborrow(),
            )
            .unbind()?
            .bind(gc.nogc());
            to_string(agent, replacement.unbind(), gc.reborrow())
                .unbind()?
                .bind(gc.nogc())
        } else {
            // c. Else,
            //     i. Assert: replaceValue is a String.
            //     ii. Let captures be a new empty List.
            //     iii. Let replacement be ! GetSubstitution(searchString,
            //          string, p, captures, undefined, replaceValue).
            get_substitution(
                agent,
                search_string.clone(),
                string.clone(),
                p,
                vec![],
                None,
                replace_template.clone().expect("replaceValue is a String"),
                gc.reborrow(),
            )
            .unbind()?
            .bind(gc.nogc())
        };
        // a. Let preserved be the substring of string from endOfLastMatch to p.
        // d. Set result to the string-concatenation of result, preserved, and replacement.
        let str = string.get(agent);
        str.push_utf16_substring(agent, &mut result, end_of_last_match, p);
        result.push_wtf8(replacement.as_wtf8_(agent));
        agent.poll_interrupt(gc.nogc()).unbind()?;
        agent
            .check_string_length(result.len(), gc.nogc())
            .unbind()?;
        // e. Set endOfLastMatch to p + searchLength.
        end_of_last_match = p + search_length;
    }
    // 15. If endOfLastMatch < the length of string, then
    //     a. Set result to the string-concatenation of result and the
    //        substring of string from endOfLastMatch.
    let str = string.get(agent);
    str.push_utf16_substring(agent, &mut result, end_of_last_match, usize::MAX);
    // 16. Return result.
    Ok(String::from_wtf8_buf(agent, result, gc.into_nogc()).into())
}

/// ### [22.1.3.19.1 GetSubstitution ( matched, str, position, captures, namedCaptures, replacementTemplate )](https://tc39.es/ecma262/#sec-getsubstitution)
///
/// The abstract operation GetSubstitution takes arguments matched (a String),
/// str (a String), position (a non-negative integer), captures (a List of
/// either Strings or undefined), namedCaptures (an Object or undefined), and
/// replacementTemplate (a String) and returns either a normal completion
/// containing a String or a throw completion. For the purposes of this
/// abstract operation, a decimal digit is a code unit in the inclusive
/// interval from 0x0030 (DIGIT ZERO) to 0x0039 (DIGIT NINE).
#[allow(clippy::too_many_arguments)]
pub(crate) fn get_substitution<'gc, 'scope>(
    agent: &mut Agent,
    scoped_matched: Scoped<'scope, String>,
    scoped_str: Scoped<'scope, String>,
    position: usize,
    scoped_captures: Vec<Option<Scoped<'scope, String>>>,
    named_captures: Option<Object>,
    scoped_replacement_template: Scoped<'scope, String>,
    mut gc: GcScope<'gc, 'scope>,
) -> JsResult<'gc, String<'gc>> {
    let named_captures = named_captures.map(|c| c.scope(agent, gc.nogc()));
    // 1. Let stringLength be the length of str.
    let string_length = scoped_str.get(agent).utf16_len_(agent);
    // 2. Assert: position ≤ stringLength.
    debug_assert!(position <= string_length);
    let template = scoped_replacement_template
        .get(agent)
        .as_bytes_(agent)
        .to_vec();
    if !template.contains(&b'$') {
        return Ok(scoped_replacement_template.get(agent).bind(gc.into_nogc()));
    }
    let push_literal = |result: &mut Wtf8Buf, from: usize, to: usize| {
        // Literal runs end at a "$" or at the end, so they are whole code
        // points.
        result.push_wtf8(Wtf8Str::from_wtf8_bytes(&template[from..to]));
    };
    // 3. Let result be the empty String.
    let mut result = Wtf8Buf::with_capacity(template.len());
    // 4. Let templateRemainder be replacementTemplate.
    // templateRemainder is template[i..]; template[literal_start..i] is
    // literal text not yet appended to result.
    let mut i = 0;
    let mut literal_start = 0;
    // 5. Repeat, while templateRemainder is not the empty String,
    while i < template.len() {
        if template[i] == b'$' {
            // Every "$1" can append the whole input: a template of many of
            // them asks for a result the script sizes.
            agent.poll_interrupt(gc.nogc()).unbind()?;
            agent
                .check_string_length(result.len(), gc.nogc())
                .unbind()?;
        }
        // a. NOTE: The following steps isolate ref (a prefix of
        //    templateRemainder), determine refReplacement (its replacement),
        //    and then append that replacement to result.
        if template[i] != b'$' || i + 1 == template.len() {
            // h. Else,
            // i. Let ref be the substring of templateRemainder from 0 to 1.
            // ii. Let refReplacement be ref.
            i += 1;
            continue;
        }
        match template[i + 1] {
            b'$' => {
                // b. If templateRemainder starts with "$$", then
                // i. Let ref be "$$".
                // ii. Let refReplacement be "$".
                push_literal(&mut result, literal_start, i);
                result.push_char('$');
                i += 2;
                literal_start = i;
            }
            b'`' => {
                // c. Else if templateRemainder starts with "$`", then
                // i. Let ref be "$`".
                // ii. Let refReplacement be the substring of str from 0 to position.
                push_literal(&mut result, literal_start, i);
                let str = scoped_str.get(agent);
                str.push_utf16_substring(agent, &mut result, 0, position);
                i += 2;
                literal_start = i;
            }
            b'&' => {
                // d. Else if templateRemainder starts with "$&", then
                // i. Let ref be "$&".
                // ii. Let refReplacement be matched.
                push_literal(&mut result, literal_start, i);
                let matched = scoped_matched.get(agent);
                result.push_wtf8(matched.as_wtf8_(agent));
                i += 2;
                literal_start = i;
            }
            b'\'' => {
                // e. Else if templateRemainder starts with "$'" (0x0024
                //    (DOLLAR SIGN) followed by 0x0027 (APOSTROPHE)), then
                // i. Let ref be "$'".
                // ii. Let matchLength be the length of matched.
                let match_length = scoped_matched.get(agent).utf16_len_(agent);
                // iii. Let tailPos be position + matchLength.
                let tail_pos = position.saturating_add(match_length);
                // iv. Let refReplacement be the substring of str from
                //     min(tailPos, stringLength).
                // v. NOTE: tailPos can exceed stringLength only if this
                //    abstract operation was invoked by a call to the intrinsic
                //    %Symbol.replace% method of %RegExp.prototype% on an
                //    object whose "exec" property is not the intrinsic
                //    %RegExp.prototype.exec%.
                push_literal(&mut result, literal_start, i);
                let str = scoped_str.get(agent);
                str.push_utf16_substring(
                    agent,
                    &mut result,
                    tail_pos.min(string_length),
                    string_length,
                );
                i += 2;
                literal_start = i;
            }
            first_digit @ b'0'..=b'9' => {
                // f. Else if templateRemainder starts with "$" followed by 1
                //    or more decimal digits, then
                // i. If templateRemainder starts with "$" followed by 2 or
                //    more decimal digits, let digitCount be 2; otherwise let
                //    digitCount be 1.
                // ii. Let digits be the substring of templateRemainder from 1 to 1 + digitCount.
                // iii. Let index be ℝ(StringToNumber(digits)).
                // iv. Assert: 0 ≤ index ≤ 99.
                let first_digit = usize::from(first_digit - b'0');
                let (mut digit_count, mut index) = match template.get(i + 2) {
                    Some(second_digit @ b'0'..=b'9') => {
                        (2, first_digit * 10 + usize::from(second_digit - b'0'))
                    }
                    _ => (1, first_digit),
                };
                // v. Let captureLen be the number of elements in captures.
                let capture_len = scoped_captures.len();
                // vi. If index > captureLen and digitCount = 2, then
                if index > capture_len && digit_count == 2 {
                    // 1. NOTE: When a two-digit replacement pattern specifies
                    //    an index exceeding the count of capturing groups, it
                    //    is treated as a one-digit replacement pattern
                    //    followed by a literal digit.
                    // 2. Set digitCount to 1.
                    // 3. Set digits to the substring of digits from 0 to 1.
                    // 4. Set index to ℝ(StringToNumber(digits)).
                    digit_count = 1;
                    index = first_digit;
                }
                // vii. Let ref be the substring of templateRemainder from 0 to
                //      1 + digitCount.
                let ref_end = i + 1 + digit_count;
                // viii. If 1 ≤ index ≤ captureLen, then
                if 1 <= index && index <= capture_len {
                    push_literal(&mut result, literal_start, i);
                    // 1. Let capture be captures[index - 1].
                    // 2. If capture is undefined, then
                    // a. Let refReplacement be the empty String.
                    // 3. Else,
                    // a. Let refReplacement be capture.
                    if let Some(capture) = &scoped_captures[index - 1] {
                        let capture = capture.get(agent);
                        result.push_wtf8(capture.as_wtf8_(agent));
                    }
                    literal_start = ref_end;
                }
                // ix. Else,
                // 1. Let refReplacement be ref.
                i = ref_end;
            }
            b'<' => {
                // g. Else if templateRemainder starts with "$<", then
                // i. Let gtPos be StringIndexOf(templateRemainder, ">", 0).
                let gt_pos = template[i..]
                    .iter()
                    .position(|&b| b == b'>')
                    .map(|gt_pos| i + gt_pos);
                let (Some(gt_pos), Some(named_captures)) = (gt_pos, named_captures.clone()) else {
                    // ii. If gtPos is not-found or namedCaptures is undefined, then
                    // 1. Let ref be "$<".
                    // 2. Let refReplacement be ref.
                    i += 2;
                    continue;
                };
                // iii. Else,
                // 1. Let ref be the substring of templateRemainder from 0 to gtPos + 1.
                push_literal(&mut result, literal_start, i);
                // 2. Let groupName be the substring of templateRemainder from 2 to gtPos.
                let mut group_name = Wtf8Buf::with_capacity(gt_pos - i - 2);
                group_name.push_wtf8(Wtf8Str::from_wtf8_bytes(&template[i + 2..gt_pos]));
                let group_name = String::from_wtf8_buf(agent, group_name, gc.nogc());
                // 3. Assert: namedCaptures is an Object.
                // 4. Let capture be ? Get(namedCaptures, groupName).
                let capture = get(
                    agent,
                    named_captures.get(agent),
                    group_name.to_property_key().unbind(),
                    gc.reborrow(),
                )
                .unbind()?
                .bind(gc.nogc());
                // 5. If capture is undefined, then
                // a. Let refReplacement be the empty String.
                if !capture.is_undefined() {
                    // 6. Else,
                    // a. Let refReplacement be ? ToString(capture).
                    let capture = to_string(agent, capture.unbind(), gc.reborrow())
                        .unbind()?
                        .bind(gc.nogc());
                    result.push_wtf8(capture.as_wtf8_(agent));
                }
                i = gt_pos + 1;
                literal_start = i;
            }
            _ => {
                // h. Else,
                // i. Let ref be the substring of templateRemainder from 0 to 1.
                // ii. Let refReplacement be ref.
                i += 1;
            }
        }
        // i. Let refLength be the length of ref.
        // j. Set templateRemainder to the substring of templateRemainder from refLength.
        // k. Set result to the string-concatenation of result and refReplacement.
    }
    push_literal(&mut result, literal_start, template.len());
    // 6. Return result.
    Ok(String::from_wtf8_buf(agent, result, gc.into_nogc()))
}

/// ### [22.1.3.35.1 ThisStringValue ( value )](https://tc39.es/ecma262/#sec-thisstringvalue)
///
/// The abstract operation ThisStringValue takes argument value (an ECMAScript
/// language value) and returns either a normal completion containing a String
/// or a throw completion.
fn this_string_value<'gc>(
    agent: &mut Agent,
    value: Value,
    gc: NoGcScope<'gc, '_>,
) -> JsResult<'gc, String<'gc>> {
    match value.bind(gc) {
        // 1. If value is a String, return value.
        Value::String(data) => Ok(data.into()),
        Value::SmallString(data) => Ok(data.into()),
        // 2. If value is an Object and value has a [[StringData]] internal slot, then
        Value::PrimitiveObject(obj) if obj.is_string_object(agent) => {
            // a. Let s be value.[[StringData]].
            // b. Assert: s is a String.
            // c. Return s.
            match obj.get(agent).data {
                PrimitiveObjectData::String(data) => Ok(data.into()),
                PrimitiveObjectData::SmallString(data) => Ok(data.into()),
                _ => unreachable!(),
            }
        }
        _ => {
            // 3. Throw a TypeError exception.
            Err(agent.throw_exception_with_static_message(
                ExceptionType::TypeError,
                "Not a string value",
                gc,
            ))
        }
    }
}

/// ### [B.2.2.2.1 CreateHTML ( string, tag, attribute, value )](https://tc39.es/ecma262/#sec-createhtml)
///
/// The abstract operation CreateHTML takes arguments string (an ECMAScript
/// language value), tag (a String), attribute (a String), and value (an
/// ECMAScript language value) and returns either a normal completion
/// containing a String or a throw completion.
#[cfg(feature = "annex-b-string")]
fn create_html<'gc>(
    agent: &mut Agent,
    string: Value,
    tag: &str,
    attribute_and_value: Option<(&str, Value)>,
    mut gc: GcScope<'gc, '_>,
) -> JsResult<'gc, String<'gc>> {
    use crate::engine::Scopable;

    let nogc = gc.nogc();
    // 1. Let str be ? RequireObjectCoercible(string).
    let string = string.bind(nogc);
    let mut attribute_and_value =
        attribute_and_value.map(|(attribute, value)| (attribute, value.bind(nogc)));
    let str = require_object_coercible(agent, string, nogc)
        .unbind()?
        .bind(nogc);

    // 2. Let S be ? ToString(str)
    let mut s = if let Some(s) = try_result_into_js(try_to_string(agent, str.unbind(), nogc))
        .unbind()?
        .bind(gc.nogc())
    {
        s
    } else {
        let attribute_and_scoped_value =
            attribute_and_value.map(|(attribute, value)| (attribute, value.scope(agent, nogc)));
        let s = to_string(agent, str.unbind(), gc.reborrow())
            .unbind()?
            .bind(gc.nogc());
        attribute_and_value = attribute_and_scoped_value
            .map(|(attribute, scoped_value)| (attribute, scoped_value.get(agent).bind(gc.nogc())));
        s
    };

    // 3. Let p1 be the string-concatenation of "<" and tag.
    // 4. If attribute is not the empty String, then
    // c. Set p1 to the string-concatenation of:
    // - p1
    // - the code unit 0x0020 (SPACE)
    // - attribute
    // - the code unit 0x003D (EQUALS SIGN)
    // - the code unit 0x0022 (QUOTATION MARK)
    // - escapedV
    // - the code unit 0x0022 (QUOTATION MARK)
    // 5. Let p2 be the string-concatenation of p1 and ">".
    // 6. Let p3 be the string-concatenation of p2 and S.
    // 7. Let p4 be the string-concatenation of p3, "</", tag, and ">".
    // 8. Return p4.
    if let Some((attribute, value)) = attribute_and_value {
        // a. Let V be ? ToString(value).
        let v = if let Some(v) = try_result_into_js(try_to_string(agent, value, gc.nogc()))
            .unbind()?
            .bind(gc.nogc())
        {
            v
        } else {
            let scoped_s = s.scope(agent, gc.nogc());
            let v = to_string(agent, value.unbind(), gc.reborrow())
                .unbind()?
                .bind(gc.nogc());
            s = scoped_s.get(agent).bind(gc.nogc());
            v
        };
        // b. Let escapedV be the String value that is the same as V except that each occurrence of the code unit 0x0022 (QUOTATION MARK) in V has been replaced with the six code unit sequence "&quot;".
        let escaped_v = v.to_string_lossy_(agent).replace('"', "&quot;");

        let s_str = s.to_string_lossy_(agent);
        Ok(String::from_string(
            agent,
            format!("<{tag} {attribute}=\"{escaped_v}\">{s_str}</{tag}>"),
            gc.into_nogc(),
        ))
    } else {
        let s_str = s.to_string_lossy_(agent);
        Ok(String::from_string(
            agent,
            format!("<{tag}>{s_str}</{tag}>"),
            gc.into_nogc(),
        ))
    }
}

enum TrimWhere {
    Start,
    End,
    StartAndEnd,
}

enum NormalizeForm {
    Nfc,
    Nfd,
    Nfkc,
    Nfkd,
}

impl FromStr for NormalizeForm {
    type Err = ();

    fn from_str(input: &str) -> Result<NormalizeForm, Self::Err> {
        match input {
            "NFC" => Ok(NormalizeForm::Nfc),
            "NFD" => Ok(NormalizeForm::Nfd),
            "NFKC" => Ok(NormalizeForm::Nfkc),
            "NFKD" => Ok(NormalizeForm::Nfkd),
            _ => Err(()),
        }
    }
}

fn unicode_normalize(s: &str, f: NormalizeForm) -> Option<std::string::String> {
    match f {
        NormalizeForm::Nfc => match is_nfc_quick(s.chars()) {
            IsNormalized::Yes => None,
            _ => Some(s.nfc().collect::<std::string::String>()),
        },
        NormalizeForm::Nfd => match is_nfd_quick(s.chars()) {
            IsNormalized::Yes => None,
            _ => Some(s.nfd().collect::<std::string::String>()),
        },
        NormalizeForm::Nfkc => match is_nfkc_quick(s.chars()) {
            IsNormalized::Yes => None,
            _ => Some(s.nfkc().collect::<std::string::String>()),
        },
        NormalizeForm::Nfkd => match is_nfkd_quick(s.chars()) {
            IsNormalized::Yes => None,
            _ => Some(s.nfkd().collect::<std::string::String>()),
        },
    }
}
