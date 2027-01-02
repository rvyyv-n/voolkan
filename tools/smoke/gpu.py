"""Sample the single NVIDIA adapter without requiring nvidia-smi or a daemon."""
from ctypes import CDLL, byref, c_uint, c_ulonglong, c_void_p, create_string_buffer
import time


class GPU:
    def __init__(self):
        self.name = None
        self.samples = []
        self.device = c_void_p()
        try:
            lib = self.lib = CDLL("libnvidia-ml.so.1")
            count = c_uint()
            name = create_string_buffer(128)
            if (lib.nvmlInit_v2() or lib.nvmlDeviceGetCount_v2(byref(count)) or count.value != 1
                    or lib.nvmlDeviceGetHandleByIndex_v2(0, byref(self.device))
                    or lib.nvmlDeviceGetName(self.device, name, len(name))):
                return
            self.name = name.value.decode()
        except (OSError, AttributeError):
            pass

    def sample(self):
        if not self.name:
            return

        def read(key, *args, result=c_uint(), index=None, divisor=1):
            function = getattr(self.lib, "nvmlDeviceGet" + key, None)
            if function is None or function(self.device, *args, byref(result)):
                return None
            return (result.value if index is None else result[index]) / divisor

        self.samples.append(dict(
            ns=time.monotonic_ns(),
            gpuPct=read("UtilizationRates", result=(c_uint * 2)(), index=0),
            coreMHz=read("ClockInfo", 0), memoryMHz=read("ClockInfo", 2),
            tempC=read("Temperature", 0), powerW=read("PowerUsage", divisor=1000),
            vramMB=read("MemoryInfo", result=(c_ulonglong * 3)(), index=2, divisor=1e6)))
