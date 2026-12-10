"""Load only an explicitly located Windows x64 extension and official runtime."""

from contextlib import ExitStack
import ctypes
import importlib.util
import os
from pathlib import Path

from .control import AbstractCamera, SafetyError


class CrSdkA7C2Camera(AbstractCamera):
    def __init__(self, shared, directory, bridge_dir, sdk_dir):
        super().__init__(shared, directory)
        self.resources = ExitStack()
        try:
            modules = list(Path(bridge_dir).resolve().glob("sony_crsdk_bridge*.pyd"))
            if len(modules) != 1:
                raise SafetyError("Build the x64 SDK bridge and specify its directory")
            spec = importlib.util.spec_from_file_location(
                "sony_crsdk_bridge", modules[0]
            )
            module = importlib.util.module_from_spec(spec)
            spec.loader.exec_module(module)
            if not module.sdk_enabled:
                raise SafetyError(
                    "Offline bridge: build again with Sony headers and Cr_Core.lib"
                )
            dll = Path(sdk_dir).resolve() / "Cr_Core.dll"
            if not dll.is_file():
                raise SafetyError("Sony runtime directory must contain Cr_Core.dll")
            self.resources.enter_context(os.add_dll_directory(str(dll.parent)))
            self.runtime = ctypes.WinDLL(str(dll))
            self.session = module.open_usb()
            self.resources.callback(self.session.close)
        except BaseException:
            self.resources.close()
            raise

    def observe(self):
        return self.session.observe()

    def _set(self, key, value):
        self.session._set(key, value)

    def _capture(self, destination):
        raw, jpeg = self.session._capture(str(destination.resolve()))
        return {"origin": "HARDWARE_VERIFIED", "raw": raw, "jpeg": jpeg}

    def __enter__(self):
        return self

    def __exit__(self, *exc):
        self.resources.close()
