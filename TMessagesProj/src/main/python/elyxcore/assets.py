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

import os
import string
from pathlib import Path
from typing import Optional, Union
from zipfile import ZipFile, ZipInfo

from android.graphics import Bitmap
from android.graphics.drawable import BitmapDrawable, Drawable
from client_utils import get_last_fragment
from file_utils import get_cache_dir
from java.io import File
from org.telegram.messenger import AndroidUtilities, ApplicationLoader, ImageLocation, SvgHelper
from org.telegram.ui.Components import RLottieDrawable


def load_data_file(path: Union[Path, ZipInfo, str], plzip: Optional[ZipFile] = None):
    from finegram import bundle

    if isinstance(path, Path):
        name, content = path.name, path.read_bytes()
    else:
        name = path.filename if isinstance(path, ZipInfo) else path
        content = plzip.read(name)
    return bundle.parse_data(content.decode("utf-8-sig"), name)


def normalize_name(name: str) -> str:
    return "".join(["_" if i not in string.ascii_letters + string.digits else i for i in name])


def _resources():
    fragment = get_last_fragment()
    context = fragment.getContext() if fragment is not None else None
    return (context or ApplicationLoader.applicationContext).getResources()


class AssetNotFoundException(Exception):
    def __init__(self, name: str, dir_path: Optional[str] = None):
        super().__init__(f"Asset \"{name}\" not found in directory {dir_path}")


class AssetsDirNotFoundException(Exception):
    def __init__(self, dir_path: Optional[str] = None):
        super().__init__(f"Directory {dir_path} does not exist")


class Asset(os.PathLike):
    def __init__(self, dir_path: Union[str, Path, File], filename: str, name: str):
        if not dir_path or not filename or not name:
            raise ValueError("dir_path, filename and name must be provided")

        if isinstance(dir_path, File):
            dir_path = str(dir_path.getAbsolutePath())

        self.dir_path = dir_path if isinstance(dir_path, Path) else Path(dir_path)
        self.name = normalize_name(name)
        self.filename = filename
        self.ext = filename.split(".")[-1]

        if not self.dir_path.exists():
            raise AssetsDirNotFoundException(str(self.dir_path))
        if not self.dir_path.is_dir():
            raise ValueError(f"Path {dir_path} is not a directory")
        if not self.path.exists():
            raise AssetNotFoundException(name, str(dir_path))

    @classmethod
    def from_path(cls, path: Union[str, Path, File]) -> "Asset":
        if isinstance(path, File):
            path = str(path.getAbsolutePath())

        if isinstance(path, str):
            path = Path(path)

        if not path.exists():
            raise FileNotFoundError(f"Path {path} does not exist")
        if not path.is_file():
            raise IsADirectoryError(f"Path {path} is not a file")

        return cls(path.parent, path.name, path.name.split(".")[0])

    @classmethod
    def temp_asset_from_url(cls, url: str, filename: str) -> "Asset":
        import requests

        filename = os.path.basename(str(filename))
        dir_ = Path(str(get_cache_dir())) / "elyx_assets"
        dir_.mkdir(parents=True, exist_ok=True)
        target = dir_ / filename
        File(str(target)).deleteOnExit()

        with requests.get(url, timeout=30) as resp:
            with open(target, "wb") as f:
                for chunk in resp.iter_content(chunk_size=8192):
                    f.write(chunk)

        return cls(dir_, filename, "_".join(filename.split(".")[:-1]) or filename)

    @property
    def path_str(self) -> str:
        return str(self.path)

    @property
    def path(self) -> Path:
        return self.dir_path.joinpath(self.filename)

    @property
    def java_file(self) -> File:
        return File(self.path_str)

    def to_image_location(self) -> ImageLocation:
        return ImageLocation.getForPath(self.path_str)

    def to_drawable(self) -> Drawable:
        return Drawable.createFromPath(self.path_str)

    def to_bitmap_drawable(self, width: int = 32, height: int = 32) -> BitmapDrawable:
        return BitmapDrawable(_resources(),
                              Bitmap.createScaledBitmap(self.to_drawable().mutate().getBitmap(), width, height, True))

    def to_lottie_drawable(self, width: int = 32, height: int = 32) -> RLottieDrawable:
        return RLottieDrawable(self.java_file, None, AndroidUtilities.dp(width), AndroidUtilities.dp(height),
                               None, False, None, 0, False)

    def to_svg_drawable(self, width: Optional[int] = None, height: Optional[int] = None, *args):
        if width and height:
            return BitmapDrawable(_resources(), self.to_svg_bitmap(width, height, *args))

        return SvgHelper.getDrawable(self.content_string())

    def to_svg_thumb(self, color_key: int, alpha: float):
        path_thumb = self.to_svg_drawable()
        if path_thumb is not None:
            path_thumb.setupGradient(color_key, alpha, False)

        return path_thumb

    def to_svg_bitmap(self, width: int = 32, height: int = 32, white: bool = False) -> Bitmap:
        return SvgHelper.getBitmap(self.content_string(), width, height, white)

    def content_bytes(self) -> bytes:
        return self.path.read_bytes()

    def content_string(self) -> str:
        return self.path.read_text(encoding="utf-8")

    def content_json(self) -> dict:
        return load_data_file(self.path)

    def content_yaml(self) -> dict:
        return load_data_file(self.path)

    def content(self):
        if self.ext in ["json", "yaml", "yml"]:
            return load_data_file(self.path)

        try:
            return self.content_string()
        except (OSError, UnicodeError):
            return self.content_bytes()

    def __fspath__(self):
        return self.path_str

    def __str__(self):
        return self.__repr__()

    def __repr__(self):
        return f"<Elyx.Asset name={self.name} path={self.path_str} ext={self.ext}>"


class Assets:
    def __init__(self, dir_path: Union[str, Path]):
        if isinstance(dir_path, str):
            dir_path = Path(dir_path)

        if not dir_path.exists():
            raise AssetsDirNotFoundException(str(dir_path))
        if not dir_path.is_dir():
            raise ValueError(f"Path {dir_path} is not a directory")
        if dir_path.parent.name == "ElyxPlugins" or dir_path.name == "plugins" or dir_path.parent.name == "plugins" or dir_path.name == "ElyxPlugins":
            raise ValueError(f"Path {dir_path} is a plugin directory")

        self.dir_path = dir_path
        self.files = {
            f.name: f
            for f in dir_path.iterdir()
        }
        self.names = {
            normalize_name(f.name.split(".")[0]): f.name
            for f in self.files.values()
        }

    @property
    def parent(self) -> "Assets":
        return Assets(self.dir_path.parent)

    def get(self, name: str) -> Union[Asset, "Assets"]:
        if "/" in name:
            parts = name.split("/", 1)
            return self.get(parts[0]).get(parts[1])

        if name not in self.names and name not in self.files:
            raise AssetNotFoundException(name, str(self.dir_path))

        path = self.dir_path.joinpath(name if name not in self.names else self.names[name])

        if path.is_dir():
            return Assets(path)

        return Asset(
            self.dir_path,
            self.names[name] if name in self.names else name,
            name if name in self.names else name.split(".")[0] or name
        )

    def __getitem__(self, item):
        return self.get(item)

    def __getattr__(self, item):
        if item.startswith("__") and item.endswith("__") or item in ("files", "names", "dir_path"):
            raise AttributeError(item)
        return self.get(item)

    def __contains__(self, item):
        return item in self.names or item in self.files

    def __iter__(self):
        return iter(self.files)

    def __len__(self):
        return len(self.files)

    def __repr__(self):
        return f"<Elyx.Assets dir_path={self.dir_path}>"

    def __str__(self):
        return self.__repr__()
