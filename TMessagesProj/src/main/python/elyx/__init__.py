# Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects

import sys

_PREFIX = "finegram_plugin_"
_PUBLIC = (
    "Asset",
    "AssetNotFoundException",
    "Assets",
    "AssetsDirNotFoundException",
    "Callback",
    "Callback2",
    "Callback3",
    "CallbackReturn",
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
_BOUND = ("assets", "metainfo", "refmap", "settings", "strings")

__all__ = _PUBLIC

_roots = {}

_cache = {}


def register(plugin_id, root):
    forget(plugin_id)
    _roots[plugin_id] = root


def forget(plugin_id):
    _roots.pop(plugin_id, None)
    for key in [key for key in _cache if key[0] == plugin_id]:
        _cache.pop(key, None)


def caller_id():
    from finegram import runtime

    frame = sys._getframe(1)
    while frame is not None:
        top = frame.f_globals.get("__name__", "").split(".", 1)[0]
        if top.startswith(_PREFIX):
            return _plugin_id_to_real(top[len(_PREFIX):])
        if top in _roots and runtime.owns_root_package(top):
            return top
        frame = frame.f_back
    owner = runtime._callback_owner.get()
    return owner[0] if owner else ""


def _plugin_id_to_real(marker):
    import re

    if marker in _roots:
        return marker
    for plugin_id in _roots:
        if re.sub(r"[^A-Za-z0-9_]", "_", plugin_id) == marker:
            return plugin_id
    return marker


class _Metainfo(dict):

    def all(self):
        return self


class _NoAssets:

    def get(self, name):
        return None

    __getitem__ = get

    def __contains__(self, name):
        return False

    def __iter__(self):
        return iter(())

    def __len__(self):
        return 0


def _table(plugin_id, kind):
    key = (plugin_id, kind)
    value = _cache.get(key)
    if value is None:
        from finegram import bundle

        root = _roots.get(plugin_id)
        if root is None:
            value = {}
        elif kind == "strings":
            value = bundle.read_strings(root)
        elif kind == "refmap":
            value = bundle.read_refmap(root)
        else:
            value = bundle.read_metainfo(root)
        _cache[key] = value
    return value


def strings_of(plugin_id):
    return _table(plugin_id, "strings")


def _bound(plugin_id, name):
    if name == "settings":
        from elyxcore.settings import SettingsController

        return SettingsController(plugin_id)
    if name == "strings":
        from elyxcore.localization import Strings

        return Strings(_table(plugin_id, "strings"))
    if name == "refmap":
        return _table(plugin_id, "refmap")
    if name == "metainfo":
        return _Metainfo(_table(plugin_id, "metainfo"))
    return _assets(plugin_id) or _NoAssets()


def _assets(plugin_id):
    from elyxcore.assets import Assets
    from finegram import bundle

    root = _roots.get(plugin_id)
    folder = bundle.assets_dir(root) if root is not None else None
    try:
        return Assets(folder) if folder else None
    except (OSError, ValueError):
        return None


def environment():
    plugin_id = caller_id()
    if not plugin_id:
        return None
    values = {name: _bound(plugin_id, name) for name in ("settings", "refmap", "metainfo")}
    found = _assets(plugin_id)
    if found is not None:
        values["assets"] = found
    if _table(plugin_id, "strings"):
        values["strings"] = _bound(plugin_id, "strings")
    return values


def __getattr__(name):
    if name in _PUBLIC:
        import elyxcore

        return getattr(elyxcore, name)
    if name in _BOUND:
        plugin_id = caller_id()
        if plugin_id:
            return _bound(plugin_id, name)
    raise AttributeError(name)
