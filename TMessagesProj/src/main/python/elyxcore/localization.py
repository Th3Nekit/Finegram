# This is the source code of the exteraGram plugins SDK.
#
# We do not and cannot prevent the use of our code,
# but be respectful and credit the original author.
#
# Copyright @exteraGram, 2022-2026
#
# Licensed under the GNU GPL v. 3 or later, with the additional terms
# in ADDITIONAL_TERMS.md in this directory.
#
# Modified for Finegram, 2026-11-25. Not the original exteraGram version.
# Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects

from __future__ import annotations

import time
from typing import Any, Dict, List, Optional

from elyxcore.utils import LazyDict

_language = ("", 0.0)


class Strings(LazyDict):
    def __init__(self, all_strings: Dict[str, Dict]):
        super().__init__()
        self.all_strings = all_strings

    @staticmethod
    def get_current_language():
        global _language
        value, stamp = _language
        now = time.monotonic()
        if value and now - stamp < 2:
            return value
        from finegram import bundle
        value = bundle._language()
        _language = (value, now)
        return value

    def _fallback(self):
        tables = self.all_strings
        table = tables.get("en")
        if isinstance(table, dict):
            return table
        return next((value for value in tables.values() if isinstance(value, dict)), tables)

    def _find(self, key, locale=None):
        table = self.all_strings.get(locale or self.get_current_language())
        res = table.get(key) if isinstance(table, dict) else None
        if res is None:
            res = self._fallback().get(key)
        return res

    def __getitem__(self, key):
        if key == "all_strings":
            return super().__getitem__(key)
        res = self._find(key)
        return key if res is None else res

    def __getattr__(self, item):
        if item.startswith("__") and item.endswith("__"):
            raise AttributeError(item)
        return self.__getitem__(item)

    def __setitem__(self, key, value):
        if key != "all_strings":
            raise RuntimeError("Strings are read-only")
        super().__setitem__(key, value)

    def __contains__(self, key):
        return self._find(key) is not None

    def get(self, key: str, default=None) -> Any:
        return self.get_with_locale(key, default)

    def get_with_locale(self, key: str, default=None, locale: str = None) -> Any:
        res = self._find(key, locale)
        if res is not None:
            return res
        return key if default is None else default

    def __call__(self, key: str, *args, default: Optional[str] = None, locale: str = None, **kwargs):
        result = self.get_with_locale(key, default, locale)
        if not isinstance(result, str) or not (args or kwargs):
            return result
        try:
            return result.format(*args, **kwargs)
        except (IndexError, KeyError, ValueError):
            pass
        try:
            return result % (args if len(args) != 1 else args[0])
        except (TypeError, ValueError):
            return result

    @staticmethod
    def pluralization_string(number: int, words: List[str]) -> str:
        if number % 10 == 1 and number % 100 != 11:
            return f"{number} {words[0]}"
        elif 2 <= number % 10 <= 4 and (number % 100 < 10 or number % 100 >= 20):
            return f"{number} {words[1]}"
        else:
            return f"{number} {words[2]}"

    def pluralize(self, number: int, key: str) -> str:
        number = int(number)
        words = self._find(key)
        if isinstance(words, (list, tuple)) and words:
            words = list(words) + [words[-1]] * (3 - len(words))
            return self.pluralization_string(number, words)
        return self._pluralize_suffixes(number, key)

    def _pluralize_suffixes(self, number: int, key: str) -> str:
        forms = {}
        for suffix in ("_one", "_few", "_many", "_other"):
            value = self._find(key + suffix)
            if value:
                forms[suffix] = str(value)
        if not forms:
            return "%d %s" % (number, self.get(key))
        tail = number % 10
        hundred = number % 100
        if tail == 1 and hundred != 11 and "_one" in forms:
            word = forms["_one"]
        elif 2 <= tail <= 4 and not 12 <= hundred <= 14 and "_few" in forms:
            word = forms["_few"]
        elif "_many" in forms:
            word = forms["_many"]
        else:
            word = forms.get("_other") or list(forms.values())[-1]
        if "%d" in word or "{}" in word:
            return word.replace("%d", str(number)).replace("{}", str(number))
        return "%d %s" % (number, word)
