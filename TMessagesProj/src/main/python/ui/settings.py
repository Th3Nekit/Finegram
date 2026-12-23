# Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects

class _Item:

    kind = "item"

    _SKIP = ("on_click", "on_change", "on_long_click", "create_sub_fragment",
             "create_view", "bind_view", "view", "attached_view_handler",
             "equals_handler", "content_equals_handler")

    def to_dict(self):
        data = {}
        for key, value in vars(self).items():
            if key.startswith("_") or key in self._SKIP:
                continue
            data[key] = value
        data["clickable"] = self.on_click is not None or self.create_sub_fragment is not None
        data["has_sub_fragment"] = self.create_sub_fragment is not None
        data["long_clickable"] = self.on_long_click is not None
        return data

    on_click = None
    on_change = None
    on_long_click = None
    create_sub_fragment = None
    link_alias = None


class Header(_Item):

    kind = "header"
    type = "header"

    def __init__(self, text=""):
        self.text = text


class Divider(_Item):

    kind = "divider"
    type = "divider"

    def __init__(self, text=None):
        self.text = text


class Text(_Item):

    kind = "text"
    type = "text"

    def __init__(self, text="", subtext=None, icon=None, accent=False, red=False,
                 on_click=None, create_sub_fragment=None, on_long_click=None,
                 link_alias=None):
        self.text = text
        self.subtext = subtext
        self.icon = icon
        self.accent = accent
        self.red = red
        self.on_click = on_click
        self.create_sub_fragment = create_sub_fragment
        self.on_long_click = on_long_click
        self.link_alias = link_alias


class Switch(_Item):

    kind = "switch"
    type = "switch"

    def __init__(self, key="", text="", default=False, subtext=None, icon=None,
                 on_change=None, on_long_click=None, link_alias=None):
        self.key = key
        self.text = text
        self.default = default
        self.subtext = subtext
        self.icon = icon
        self.on_change = on_change
        self.on_long_click = on_long_click
        self.link_alias = link_alias


class Selector(_Item):

    kind = "selector"
    type = "selector"

    def __init__(self, key="", text="", default=0, items=None, icon=None,
                 on_change=None, on_long_click=None, link_alias=None):
        self.key = key
        self.text = text
        self.default = default
        self.items = list(items or [])
        self.icon = icon
        self.on_change = on_change
        self.on_long_click = on_long_click
        self.link_alias = link_alias


class Input(_Item):

    kind = "input"
    type = "input"

    def __init__(self, key="", text="", default="", subtext=None, icon=None,
                 on_change=None, on_long_click=None, link_alias=None):
        self.key = key
        self.text = text
        self.default = default
        self.subtext = subtext
        self.icon = icon
        self.on_change = on_change
        self.on_long_click = on_long_click
        self.link_alias = link_alias


class EditText(_Item):

    kind = "edittext"
    type = "edit_text"

    def __init__(self, key="", hint="", default="", multiline=False, max_length=256,
                 mask=None, on_change=None, text=None):
        self.key = key
        self.hint = hint
        self.text = text if text is not None else hint
        self.default = default
        self.multiline = multiline
        self.max_length = max_length
        self.mask = mask
        self.on_change = on_change


class Slider(_Item):

    kind = "slider"
    type = "slider"

    def __init__(self, key="", text="", default=0, minimum=0, maximum=100, step=1,
                 subtext=None, on_change=None):
        self.key = key
        self.text = text
        self.default = default
        self.minimum = minimum
        self.maximum = maximum
        self.step = step
        self.subtext = subtext
        self.on_change = on_change


class Custom(_Item):

    kind = "custom"
    type = "custom"

    def __init__(self, create_view=None, bind_view=None, view=None, item=None, text=None,
                 subtext=None, divider=False, on_click=None, on_long_click=None,
                 link_alias=None, factory=None, factory_args=None):
        self.create_view = create_view
        self.bind_view = bind_view
        self.view = view
        self.item = item
        self.text = text
        self.subtext = subtext
        self.divider = divider
        self.on_click = on_click
        self.on_long_click = on_long_click
        self.link_alias = link_alias
        self.factory = factory
        self.factory_args = factory_args

        if self.view is not None and self.create_view is None:
            prebuilt = self.view
            self.create_view = lambda context, _view=prebuilt: _view

    def to_dict(self):
        data = super().to_dict()
        data.pop("factory", None)
        data.pop("factory_args", None)
        if self.factory is not None:
            data["clickable"] = True
        return data


class SimpleSettingFactory:

    def __init__(self, custom_name=None, create_view_fn=None, bind_view_fn=None,
                 attached_view_handler=None, equals_handler=None,
                 content_equals_handler=None, is_clickable=True, is_shadow=False,
                 on_click_handler=None, on_long_click_handler=None, link_alias=None,
                 create_view=None, bind_view=None, attached_view=None,
                 equals=None, content_equals=None, on_click=None, on_long_click=None,
                 **extra):
        if callable(custom_name):
            if bind_view_fn is not None and attached_view_handler is None and attached_view is None:
                attached_view_handler = bind_view_fn
                bind_view_fn = None
            if create_view_fn is not None and bind_view_fn is None and bind_view is None:
                bind_view_fn = create_view_fn
            create_view_fn = custom_name
            custom_name = None
        self.custom_name = custom_name
        self.create_view_fn = create_view_fn if create_view_fn is not None else create_view
        self.bind_view_fn = bind_view_fn if bind_view_fn is not None else bind_view
        self.attached_view_handler = attached_view_handler if attached_view_handler is not None else attached_view
        self.equals_handler = equals_handler if equals_handler is not None else equals
        self.content_equals_handler = content_equals_handler if content_equals_handler is not None else content_equals
        self.is_clickable = is_clickable
        self.is_shadow = is_shadow
        self.on_click_handler = on_click_handler if on_click_handler is not None else on_click
        self.on_long_click_handler = on_long_click_handler if on_long_click_handler is not None else on_long_click
        self.link_alias = link_alias
        self.extra = extra

    def create(self, *args, **kwargs):
        return self(*args, **kwargs)

    @staticmethod
    def _invoke_with_fallback(fn, primary_args, fallback_lists, call_kwargs):
        import inspect
        try:
            sig = inspect.signature(fn)
            params = list(sig.parameters.values())
            has_varargs = any(p.kind == inspect.Parameter.VAR_POSITIONAL for p in params)
            has_varkw = any(p.kind == inspect.Parameter.VAR_KEYWORD for p in params)
            pos_count = sum(1 for p in params if p.kind in (
                inspect.Parameter.POSITIONAL_ONLY, inspect.Parameter.POSITIONAL_OR_KEYWORD))
            if has_varargs:
                return fn(*primary_args, **call_kwargs) if has_varkw else fn(*primary_args)
            for candidate in fallback_lists:
                if len(candidate) == pos_count:
                    return fn(*candidate, **call_kwargs) if has_varkw else fn(*candidate)
            if pos_count <= len(primary_args):
                return fn(*primary_args[:pos_count], **call_kwargs) if has_varkw else fn(*primary_args[:pos_count])
        except (ValueError, TypeError):
            pass
        for candidate in fallback_lists:
            try:
                return fn(*candidate)
            except TypeError:
                continue
        return fn(primary_args[0])

    def __call__(self, *args, **kwargs):
        factory = self
        call_kwargs = dict(kwargs)
        link_alias = call_kwargs.pop("link_alias", factory.link_alias)
        divider = call_kwargs.pop("divider", not factory.is_shadow)
        on_click = call_kwargs.pop("on_click", factory.on_click_handler if factory.is_clickable else None)
        on_long_click = call_kwargs.pop("on_long_click", factory.on_long_click_handler)

        def create_view(context):
            if factory.create_view_fn is None:
                return None
            try:
                from org.telegram.messenger import UserConfig
                account = UserConfig.selectedAccount
            except Exception:
                account = 0
            primary = (context, None, account, 0, None)
            fallbacks = [
                (context, *args),
                (context, None, account, 0, None),
                (context, None, account, 0),
                (context, None),
                (context,),
            ]
            view = factory._invoke_with_fallback(factory.create_view_fn, primary, fallbacks, call_kwargs)
            if view is not None and factory.attached_view_handler is not None:
                try:
                    factory._invoke_with_fallback(
                        factory.attached_view_handler,
                        (view, None, account, 0, None),
                        [(view, *args), (view, None), (view,)],
                        call_kwargs,
                    )
                except Exception:
                    pass
            return view

        def bind_view(view):
            if factory.bind_view_fn is None:
                return
            try:
                from org.telegram.messenger import UserConfig
                account = UserConfig.selectedAccount
            except Exception:
                account = 0
            primary = (view, None, divider, account, None)
            fallbacks = [
                (view, *args),
                (view, None, divider, account, None),
                (view, None, divider, account),
                (view, None, divider),
                (view, None),
                (view,),
            ]
            factory._invoke_with_fallback(factory.bind_view_fn, primary, fallbacks, call_kwargs)

        row = Custom(
            create_view=create_view,
            bind_view=bind_view if factory.bind_view_fn is not None else None,
            on_click=on_click,
            on_long_click=on_long_click,
            divider=divider,
            link_alias=link_alias,
        )
        row.custom_name = factory.custom_name
        row.attached_view_handler = factory.attached_view_handler
        row.equals_handler = factory.equals_handler
        row.content_equals_handler = factory.content_equals_handler
        row.is_clickable = factory.is_clickable
        row.is_shadow = factory.is_shadow
        return row
