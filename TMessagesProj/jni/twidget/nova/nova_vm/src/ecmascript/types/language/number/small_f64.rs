// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.

use super::small_integer::seven_bytes_after_zero;
use crate::ecmascript::{SmallInteger, number_value};

/// ### [6.1.6.1 The Number Type](https://tc39.es/ecma262/#sec-ecmascript-language-types-number-type)
///
/// Stack-allocated floating-point [`Number`] data. Internally, the value is a
/// double with 8 trailing zeroes that are cut off to produce a 56-bit value.
///
/// [`Number`]: crate::ecmascript::Number
#[derive(Clone, Copy, PartialEq)]
pub struct SmallF64 {
    data: [u8; 7],
}
number_value!(SmallF64);

impl core::fmt::Debug for SmallF64 {
    fn fmt(&self, f: &mut core::fmt::Formatter<'_>) -> core::fmt::Result {
        write!(f, "{}", Into::<f64>::into(*self))
    }
}

impl SmallF64 {
    pub(crate) const _DEF: Self = Self { data: [0; 7] };

    /// Get the f64 value.
    #[inline]
    pub fn into_f64(self) -> f64 {
        self.into()
    }

    #[inline(always)]
    fn can_convert(value: f64) -> bool {
        if value.to_bits().trailing_zeros() < 8 {
            false
        } else if value.is_nan() {
            true
        } else if value.fract() == 0.0 {
            // SmallF64 is not allowed to be an integer: It should become a
            // SmallInteger.
            if value == -0.0 {
                // Well that's not representable as an integer!
                true
            } else {
                let range = const { (SmallInteger::MIN as f64)..=(SmallInteger::MAX as f64) };
                // If the integer is in the JS SafeInteger range, it should
                // become a SmallInteger: We don't want it here.
                !range.contains(&value)
            }
        } else {
            true
        }
    }

    /// ## Correctness
    ///
    /// The f64 must have 8 or more trailing zeros, or its lowest byte is lost.
    #[inline]
    fn from_f64_unchecked(mut value: f64) -> SmallF64 {
        if value.is_nan() {
            // Canonicalize NaNs.
            value = f64::NAN;
        }
        let bytes = u64::to_ne_bytes(value.to_bits());

        let data = if cfg!(target_endian = "little") {
            [
                bytes[1], bytes[2], bytes[3], bytes[4], bytes[5], bytes[6], bytes[7],
            ]
        } else {
            [
                bytes[0], bytes[1], bytes[2], bytes[3], bytes[4], bytes[5], bytes[6],
            ]
        };

        Self { data }
    }
}

impl SmallF64 {
    /// `SmallF64::try_from(value)` as part of whoever asks: for the Number
    /// made of an element of a TypedArray where its view was last seen,
    /// which makes no call.
    #[inline(always)]
    pub(crate) fn of_double(value: f64) -> Option<Self> {
        if SmallF64::can_convert(value) {
            Some(Self::from_f64_unchecked(value))
        } else {
            None
        }
    }
}

impl TryFrom<f64> for SmallF64 {
    type Error = ();
    fn try_from(value: f64) -> Result<Self, Self::Error> {
        if SmallF64::can_convert(value) {
            Ok(Self::from_f64_unchecked(value))
        } else {
            Err(())
        }
    }
}

#[cfg(feature = "proposal-float16array")]
impl From<f16> for SmallF64 {
    fn from(value: f16) -> Self {
        // Note: All floats have 8 trailing zeros when converted to double.
        Self::from_f64_unchecked(value as f64)
    }
}

impl From<f32> for SmallF64 {
    fn from(value: f32) -> Self {
        Self::from_f64_unchecked(value as f64)
    }
}

impl From<SmallF64> for f64 {
    fn from(value: SmallF64) -> Self {
        let SmallF64 { data } = value;

        let number = seven_bytes_after_zero(data);

        // The enum repr zero is the first byte
        if cfg!(target_endian = "little") {
            // In little endian that is the least significant byte, which is
            // exactly where we want it.
            f64::from_bits(number)
        } else {
            // In big endian that is the most significant byte. We want to shift
            // up one byte to "pop off" the zero and bring a zero byte in to
            // the least significant byte.
            f64::from_bits(number << 8)
        }
    }
}

#[test]
fn valid_small_integers() {
    assert_eq!(1.0 / 2.0, SmallF64::from(1.0f32 / 2.0).into_f64());
    assert_eq!(1.0 / 4.0, SmallF64::from(1.0f32 / 4.0).into_f64());
    assert!(SmallF64::try_from(f64::NAN).unwrap().into_f64().is_nan());
    assert!(
        SmallF64::try_from(f64::INFINITY)
            .unwrap()
            .into_f64()
            .is_infinite()
            && SmallF64::try_from(f64::INFINITY)
                .unwrap()
                .into_f64()
                .is_sign_positive()
    );
    assert!(
        SmallF64::try_from(f64::NEG_INFINITY)
            .unwrap()
            .into_f64()
            .is_infinite()
            && SmallF64::try_from(f64::NEG_INFINITY)
                .unwrap()
                .into_f64()
                .is_sign_negative()
    );
    assert_eq!(
        f64::EPSILON,
        SmallF64::try_from(f64::EPSILON).unwrap().into_f64()
    );
}

#[test]
fn invalid_small_integers() {
    assert_eq!(SmallF64::try_from(1.0 / 3.0), Err(()));
    assert_eq!(SmallF64::try_from(f64::MAX), Err(()));
    assert_eq!(SmallF64::try_from(f64::MIN), Err(()));
}
