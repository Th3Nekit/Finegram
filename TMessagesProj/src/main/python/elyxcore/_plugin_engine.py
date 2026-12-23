# Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects

from base_plugin import BasePlugin
from finegram import runtime
from hook_utils import find_class


class _ElyxBridgePlugin(BasePlugin):

    id = "__elyx_engine__"
    name = "ElyxEngine"


class ElyxEngine:

    _instance = None

    def __init__(self):
        self._plugin = _ElyxBridgePlugin()
        self._hooks = []

    @classmethod
    def get_instance(cls):
        if cls._instance is None:
            cls._instance = cls()
        return cls._instance

    @classmethod
    def find_class(cls, class_name):
        return find_class(class_name)

    @classmethod
    def hook_method(cls, method, handler=None, priority=None, before=None, after=None, **kwargs):
        inst = cls.get_instance()
        token = inst._plugin.hook_method(
            method, hook=handler, priority=priority, before=before, after=after, **kwargs
        )
        if token is not None:
            inst._hooks.append(token)
        return token

    @classmethod
    def hook_all_methods(cls, clazz, method_name, handler=None, priority=None, before=None, after=None, **kwargs):
        inst = cls.get_instance()
        tokens = inst._plugin.hook_all_methods(
            clazz, method_name, hook=handler, priority=priority, before=before, after=after, **kwargs
        )
        if tokens:
            inst._hooks.extend(tokens)
        return tokens

    @classmethod
    def hook_all_constructors(cls, clazz, handler=None, priority=None, before=None, after=None, **kwargs):
        inst = cls.get_instance()
        tokens = inst._plugin.hook_all_constructors(
            clazz, hook=handler, priority=priority, before=before, after=after, **kwargs
        )
        if tokens:
            inst._hooks.extend(tokens)
        return tokens

    @classmethod
    def unhook(cls, handle):
        if handle is None:
            return
        if isinstance(handle, (list, tuple)):
            for item in handle:
                cls.unhook(item)
            return
        try:
            cls.get_instance()._plugin.unhook_method(handle)
        except Exception:
            try:
                runtime.unhook_member(handle)
            except Exception:
                if hasattr(handle, "unhook"):
                    try:
                        handle.unhook()
                    except Exception:
                        pass

    @classmethod
    def unhook_method(cls, handle):
        cls.unhook(handle)
