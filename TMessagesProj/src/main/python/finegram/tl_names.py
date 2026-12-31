# Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects

import builtins
import types

_PACKAGE = "org.telegram.tlgen."
_OLD_PACKAGES = ("org.telegram.tgnet", "org.telegram.tgnet.tl")

_bridge = None
_installed = False
_outers = {}


def set_bridge(bridge):
    global _bridge
    _bridge = bridge


def _renamed(outer, name):
    if _bridge is None:
        return None
    value = _bridge.tlName(outer, name)
    return None if value is None else str(value)


class _ConstantType(type):
    def __new__(mcs, name, constant):
        return super().__new__(mcs, name, (), {})

    def __init__(cls, name, constant):
        super().__init__(name, (), {})
        cls._constant = constant

    def __call__(cls):
        return cls._constant

    def __instancecheck__(cls, value):
        if value is None:
            return False
        if cls._constant.equals(value):
            return True
        return bool(cls._constant.equals(getattr(value, "value", None)))


def _load(outer, name):
    from java import jclass
    path = _renamed(outer, name)
    if path is None:
        return None
    class_name, _, constant = path.partition(".")
    value = jclass(_PACKAGE + class_name)
    return _ConstantType(name, getattr(value, constant)) if constant else value


class _Outer:
    def __init__(self, name, java_class):
        self.__dict__["_name"] = name
        self.__dict__["_java"] = java_class

    def __getattr__(self, name):
        if name.startswith("__"):
            raise AttributeError(name)
        value = None
        if self._java is not None:
            value = getattr(self._java, name, None)
        if value is None:
            value = _load(self._name, name)
        if value is None:
            raise AttributeError(f"{self._name} has no attribute '{name}'")
        if isinstance(value, type):
            self.__dict__[name] = value
        return value

    def __setattr__(self, name, value):
        setattr(self._java, name, value)

    def __repr__(self):
        return f"<class '{self._name}'>"


def _is_outer(name):
    return name == "TLRPC" or name.startswith("TL_")


def _outer(package, name):
    value = _outers.get(name)
    if value is None:
        from java import jclass
        java_class = None
        for candidate in (package,) + _OLD_PACKAGES:
            try:
                java_class = jclass(candidate + "." + name)
                break
            except Exception:
                continue
        value = _outers[name] = _Outer(name, java_class)
    return value


def find(class_name):
    from java import jclass
    text = str(class_name)
    if text.startswith("org.telegram.tgnet."):
        try:
            return jclass(text)
        except Exception:
            path = text[len("org.telegram.tgnet."):].removeprefix("tl.").replace("$", ".")
            outer, _, name = path.partition(".")
            value = _load(outer, name) if name else None
            if value is None:
                raise
            return value
    return jclass(text)


class _JavaModule(types.ModuleType):
    def __init__(self, module):
        super().__init__("java")
        self.__dict__["_module"] = module
        self.__dict__["jclass"] = find

    def __getattr__(self, name):
        return getattr(self._module, name)


def install():
    global _installed
    if _installed:
        return
    _installed = True
    original = builtins.__import__

    def importer(name, globals=None, locals=None, fromlist=(), level=0):
        if level == 0 and fromlist:
            if name in _OLD_PACKAGES:
                outers = [item for item in fromlist if _is_outer(item)]
                if outers:
                    result = types.SimpleNamespace()
                    rest = tuple(item for item in fromlist if not _is_outer(item))
                    if rest:
                        module = original(name, globals, locals, rest, level)
                        for item in rest:
                            setattr(result, item, getattr(module, item))
                    for item in outers:
                        setattr(result, item, _outer(name, item))
                    return result
            elif name == "java" and "jclass" in fromlist and not str((globals or {}).get("__name__", "")).startswith("finegram."):
                return _JavaModule(original(name, globals, locals, fromlist, level))
        return original(name, globals, locals, fromlist, level)

    builtins.__import__ = importer
