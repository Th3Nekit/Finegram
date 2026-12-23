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
# Modified for Finegram, 2026-12-07. Not the original exteraGram version.
# Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects

from __future__ import annotations

from typing import Any

from android.view import View
from java.lang import Runnable as JavaRunnable
from org.telegram.messenger import Utilities

from elyxcore._plugin_engine import ElyxEngine
from elyxcore.assets import (
    Asset,
    AssetNotFoundException,
    Assets,
    AssetsDirNotFoundException,
)
from elyxcore.localization import Strings
from elyxcore.settings import SettingsController
from elyxcore.utils import LazyDict, gen, gen2, mvel_execute

__version__ = "1.4.6.5"

OnClickListener = gen(View.OnClickListener, "onClick")
Runnable = gen(JavaRunnable, "run")
Callback = gen(Utilities.Callback, "run")
Callback2 = gen(Utilities.Callback2, "run")
Callback3 = gen(Utilities.Callback3, "run")
CallbackReturn = gen(Utilities.CallbackReturn, "run", True)


def get_environment() -> dict[str, Any]:
    import elyx

    values = elyx.environment()
    if values is None:
        raise RuntimeError("Elyx environment is only available from plugin code")
    return values


def import_module(name: str, package: str | None = None):
    import elyx
    from finegram import runtime

    return runtime.import_bundle_module(elyx.caller_id(), name, package)


__all__ = (
    "Asset",
    "AssetNotFoundException",
    "Assets",
    "AssetsDirNotFoundException",
    "Callback",
    "Callback2",
    "Callback3",
    "CallbackReturn",
    "ElyxEngine",
    "LazyDict",
    "OnClickListener",
    "Runnable",
    "SettingsController",
    "Strings",
    "gen",
    "gen2",
    "get_environment",
    "import_module",
    "mvel_execute",
)
