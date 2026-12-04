// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.

//! Owned values in and out of the engine.

use nova_vm::{
    ecmascript::{
        Agent, ArgumentsList, ArrayBuffer, ExceptionType, InternalMethods, JsResult, Number,
        Object, PropertyKey, String as JsString, TypedArray, Value,
    },
    engine::{Bindable, GcScope, NoGcScope, Scopable},
};
use wtf8::{CodePoint, Wtf8Buf};

use crate::{ArgumentMode, Error, MAX_HOST_ARGUMENTS, Shared, hooks, limits};

/// The element type of a typed array argument.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
#[repr(u8)]
pub enum TypedArrayKind {
    Int8 = 1,
    Uint8 = 2,
    Uint8Clamped = 3,
    Int16 = 4,
    Uint16 = 5,
    Int32 = 6,
    Uint32 = 7,
    BigInt64 = 8,
    BigUint64 = 9,
    Float32 = 10,
    Float64 = 11,
}

/// An argument of a host function call.
#[derive(Debug, Clone, PartialEq)]
pub enum HostArg {
    /// Anything that is not a string or a number (or a typed array, when the
    /// function takes bytes), including a detached or out-of-bounds view.
    Other,
    /// A string, as WTF-8: UTF-8 with each lone surrogate as its own 3-byte
    /// sequence (what QuickJS hands its hosts; a UTF-8 decoder replaces it).
    String(Vec<u8>),
    /// A number.
    Number(f64),
    /// A copy of the bytes a typed array views.
    Bytes {
        kind: TypedArrayKind,
        bytes: Vec<u8>,
    },
}

/// What a host function returns to the script.
#[derive(Debug, Clone, PartialEq)]
pub enum HostReturn {
    Undefined,
    Null,
    String(String),
    /// A string as bytes: UTF-8, or the WTF-8 of [`HostArg::String`] (a lone
    /// surrogate as its own 3-byte sequence), so that a string the engine
    /// handed out comes back unchanged. Any other byte that is not part of a
    /// UTF-8 sequence becomes U+FFFD.
    StringBytes(Vec<u8>),
    Number(f64),
    /// A new ArrayBuffer holding a copy of the bytes.
    ArrayBuffer(Vec<u8>),
    /// The call throws a RangeError with this message, which the script may
    /// catch: how a host refuses an argument (one that is too long, say).
    RangeError(String),
}

/// The value a script evaluation or a call completed with: strings (as
/// WTF-8, see [`HostArg::String`]) and numbers; anything else is `Undefined`.
#[derive(Debug, Clone, PartialEq)]
pub enum Completion {
    Undefined,
    String(Vec<u8>),
    Number(f64),
}

/// A string from bytes a host hands in: UTF-8, or WTF-8 as the engine hands
/// strings out (a lone surrogate as its own 3-byte sequence). Any other byte
/// that is not part of a UTF-8 sequence becomes U+FFFD.
pub(crate) fn string_from_bytes<'gc>(
    agent: &mut Agent,
    bytes: &[u8],
    gc: NoGcScope<'gc, '_>,
) -> JsString<'gc> {
    match core::str::from_utf8(bytes) {
        Ok(text) => JsString::from_str(agent, text, gc),
        Err(_) => JsString::from_wtf8_buf(agent, wtf8_lossy(bytes), gc),
    }
}

fn wtf8_lossy(bytes: &[u8]) -> Wtf8Buf {
    let mut buf = Wtf8Buf::with_capacity(bytes.len());
    let mut rest = bytes;
    while !rest.is_empty() {
        let error = match core::str::from_utf8(rest) {
            Ok(valid) => {
                buf.push_str(valid);
                break;
            }
            Err(error) => error,
        };
        let (valid, after) = rest.split_at(error.valid_up_to());
        buf.push_str(&String::from_utf8_lossy(valid));
        if let [0xED, second @ 0xA0..=0xBF, third @ 0x80..=0xBF, ..] = after {
            // A surrogate as generalized UTF-8; `push` joins a trail
            // surrogate with a lead one before it, as WTF-8 requires.
            let code = 0xD000 | (u32::from(second & 0x3F) << 6) | u32::from(third & 0x3F);
            match CodePoint::from_u32(code) {
                Some(surrogate) => buf.push(surrogate),
                None => buf.push_char('\u{FFFD}'),
            }
            rest = after.get(3..).unwrap_or(&[]);
        } else {
            buf.push_char('\u{FFFD}');
            let skip = error.error_len().unwrap_or(after.len()).max(1);
            rest = after.get(skip..).unwrap_or(&[]);
        }
    }
    buf
}

/// Bytes of arguments that are copied for a host function without asking
/// the limit: what any call may take.
const COPIED_UNASKED: usize = 4096;

fn number_of(agent: &Agent, value: Value) -> Option<f64> {
    Number::try_from(value)
        .ok()
        .map(|number| number.into_f64(agent))
}

/// The kind of a TypedArray and the bytes of its elements where they are.
fn typed_array_view<'a>(agent: &'a Agent, value: Value<'a>) -> Option<(TypedArrayKind, &'a [u8])> {
    let array = TypedArray::try_from(value).ok()?;
    let (kind, element_size) = match array {
        TypedArray::Int8Array(_) => (TypedArrayKind::Int8, 1),
        TypedArray::Uint8Array(_) => (TypedArrayKind::Uint8, 1),
        TypedArray::Uint8ClampedArray(_) => (TypedArrayKind::Uint8Clamped, 1),
        TypedArray::Int16Array(_) => (TypedArrayKind::Int16, 2),
        TypedArray::Uint16Array(_) => (TypedArrayKind::Uint16, 2),
        TypedArray::Int32Array(_) => (TypedArrayKind::Int32, 4),
        TypedArray::Uint32Array(_) => (TypedArrayKind::Uint32, 4),
        TypedArray::BigInt64Array(_) => (TypedArrayKind::BigInt64, 8),
        TypedArray::BigUint64Array(_) => (TypedArrayKind::BigUint64, 8),
        TypedArray::Float32Array(_) => (TypedArrayKind::Float32, 4),
        TypedArray::Float64Array(_) => (TypedArrayKind::Float64, 8),
        #[allow(unreachable_patterns)]
        _ => return None,
    };
    let buffer = array.get_viewed_array_buffer(agent);
    if buffer.is_detached(agent) {
        return None;
    }
    let data = buffer.as_slice(agent);
    let offset = array.byte_offset(agent);
    let end = match array.array_length(agent) {
        Some(length) => offset.checked_add(length.checked_mul(element_size)?)?,
        None => {
            let available = data.len().checked_sub(offset)?;
            offset + available / element_size * element_size
        }
    };
    Some((kind, data.get(offset..end)?))
}

fn typed_array_bytes(agent: &Agent, value: Value) -> Option<HostArg> {
    typed_array_view(agent, value).map(|(kind, bytes)| HostArg::Bytes {
        kind,
        bytes: bytes.to_vec(),
    })
}

/// How many bytes [`host_arg`] copies out of the heap for `value`.
fn host_arg_bytes(agent: &Agent, value: Value, mode: ArgumentMode) -> usize {
    if let Ok(string) = JsString::try_from(value) {
        return string.len(agent);
    }
    if mode == ArgumentMode::ValuesAndBytes && number_of(agent, value).is_none() {
        return typed_array_view(agent, value).map_or(0, |(_, bytes)| bytes.len());
    }
    0
}

fn host_arg(agent: &Agent, value: Value, mode: ArgumentMode) -> HostArg {
    if let Ok(string) = JsString::try_from(value) {
        return HostArg::String(string.as_wtf8(agent).as_bytes().to_vec());
    }
    if let Some(number) = number_of(agent, value) {
        return HostArg::Number(number);
    }
    if mode == ArgumentMode::ValuesAndBytes
        && let Some(bytes) = typed_array_bytes(agent, value)
    {
        return bytes;
    }
    HostArg::Other
}

/// The body of every host function: converts the arguments, calls the host
/// with the slot's id, converts what it returns. Runs no JavaScript.
pub(crate) fn dispatch<'gc>(
    slot: usize,
    agent: &mut Agent,
    args: ArgumentsList,
    gc: GcScope<'gc, '_>,
) -> JsResult<'gc, Value<'gc>> {
    let gc = gc.into_nogc();
    let args = args.bind(gc);
    let Some(shared) = hooks::current() else {
        return Ok(Value::Undefined);
    };
    let Some(slot) = shared.slots.borrow().get(slot).copied() else {
        return Ok(Value::Undefined);
    };
    let count = args.len().min(MAX_HOST_ARGUMENTS);
    // The host is handed copies: of up to eight strings or buffers, each as
    // long as the script made it, and one string or buffer may be all eight.
    // They are asked of the limit together before any is made, as one
    // allocation of their size is.
    let copied = (0..count).fold(0usize, |bytes, index| {
        bytes.saturating_add(host_arg_bytes(agent, args.get(index), slot.mode))
    });
    if copied > COPIED_UNASKED {
        agent.check_allocation(copied, gc)?;
    }
    let mut converted = Vec::with_capacity(count);
    for index in 0..count {
        converted.push(host_arg(agent, args.get(index), slot.mode));
    }
    let returned = shared.host.call(slot.id, converted);
    to_value(agent, returned, gc)
}

fn to_value<'gc>(
    agent: &mut Agent,
    value: HostReturn,
    gc: NoGcScope<'gc, '_>,
) -> JsResult<'gc, Value<'gc>> {
    Ok(match value {
        HostReturn::Undefined => Value::Undefined,
        HostReturn::Null => Value::Null,
        HostReturn::String(text) => JsString::from_string(agent, text, gc).into(),
        HostReturn::StringBytes(bytes) => string_from_bytes(agent, &bytes, gc).into(),
        HostReturn::Number(number) => Number::from_f64(agent, number, gc).into(),
        HostReturn::ArrayBuffer(bytes) => {
            let buffer = ArrayBuffer::new(agent, bytes.len(), gc)?;
            buffer.as_mut_slice(agent).copy_from_slice(&bytes);
            buffer.into()
        }
        HostReturn::RangeError(message) => {
            return Err(agent.throw_exception(ExceptionType::RangeError, message, gc));
        }
    })
}

/// `globalThis[name]`; getters run.
pub(crate) fn get_global<'gc>(
    agent: &mut Agent,
    name: &str,
    gc: GcScope<'gc, '_>,
) -> JsResult<'gc, Value<'gc>> {
    let key = PropertyKey::from_str(agent, name, gc.nogc());
    let global = agent.current_realm(gc.nogc()).global_object(agent);
    global
        .unbind()
        .internal_get(agent, key.unbind(), global.unbind().into(), gc)
}

/// What a script completed with, or how it failed.
pub(crate) fn completion(
    agent: &mut Agent,
    shared: &Shared,
    result: JsResult<Value>,
    gc: GcScope,
) -> Result<Completion, Error> {
    match result {
        Ok(value) => {
            if let Ok(string) = JsString::try_from(value) {
                let len = string.len(agent);
                if len > COPIED_UNASKED
                    && let Err(refused) = agent.check_allocation(len, gc.nogc())
                {
                    return Err(self::error(agent, shared, refused.value().unbind(), gc));
                }
                Ok(Completion::String(
                    string.as_wtf8(agent).as_bytes().to_vec(),
                ))
            } else if let Some(number) = number_of(agent, value) {
                Ok(Completion::Number(number))
            } else {
                Ok(Completion::Undefined)
            }
        }
        Err(error) => Err(self::error(agent, shared, error.value().unbind(), gc)),
    }
}

/// The error for a thrown value: the engine's termination if it ended the
/// script, else the exception's text.
pub(crate) fn error(agent: &mut Agent, _shared: &Shared, thrown: Value, gc: GcScope) -> Error {
    if let Some(error) = limits::take_termination(agent) {
        return error;
    }
    let text = describe(agent, thrown, gc);
    if let Some(error) = limits::take_termination(agent) {
        return error;
    }
    if limits::is_allocation_refused(agent, &text) {
        return Error::OutOfMemory;
    }
    Error::Exception(text)
}

fn string_property(
    agent: &mut Agent,
    object: Object,
    name: &'static str,
    gc: GcScope,
) -> Option<String> {
    let key = PropertyKey::from_static_str(agent, name, gc.nogc());
    let value = object
        .unbind()
        .internal_get(agent, key.unbind(), object.unbind().into(), gc)
        .ok()?;
    JsString::try_from(value)
        .ok()
        .map(|string| string.to_string_lossy(agent).into_owned())
}

/// `name: message` (and the stack, if the error has one as a string), as
/// the QuickJS hosts print exceptions; any other value as a string.
fn describe(agent: &mut Agent, thrown: Value, mut gc: GcScope) -> String {
    let thrown = thrown.bind(gc.nogc());
    if let Ok(object) = Object::try_from(thrown) {
        let object = object.scope(agent, gc.nogc());
        let name = string_property(agent, object.get(agent), "name", gc.reborrow());
        let message = string_property(agent, object.get(agent), "message", gc.reborrow());
        let stack = string_property(agent, object.get(agent), "stack", gc.reborrow());
        if name.is_some() || message.is_some() {
            let mut text = format!(
                "{}: {}",
                name.as_deref().unwrap_or("Error"),
                message.as_deref().unwrap_or("")
            );
            if let Some(stack) = stack {
                text.push('\n');
                text.push_str(&stack);
            }
            return text;
        }
        let value: Value = object.get(agent).into();
        return value
            .unbind()
            .string_repr(agent, gc.reborrow())
            .to_string_lossy(agent)
            .into_owned();
    }
    thrown
        .unbind()
        .string_repr(agent, gc.reborrow())
        .to_string_lossy(agent)
        .into_owned()
}
