# Gunyah EDK2 multi-core GICC/GICR experiment

Firmware source experiment for MediaTek iPA2575 (GenieZone/crosvm) multi-core Windows bring-up. The built firmware is `edk2-gunyah-multicore.fd`, 4 MiB, SHA-256 `0a323730506ab75bb18aee1bb0fa9c30e443de5f9ff0ea3e3fc80994852ef8f9`.

## What is here

- `multicore-gicc.patch`: focused change on top of the HyperWin EDK2 stack (`edk2` at `b7a715f` + HyperWin `hyperwin-edk2.patch` + edk2-gunyah `0000`-`0007`). It edits `DynamicTablesPkg/Library/FdtHwInfoParserLib/Arm/Gic/ArmGicCParser.c`.
- The firmware binary is not committed here; it was built locally and has the SHA-256 above.

## What the patch changes

1. Infers the vCPU count from the GICv3 GICR region size (`GicRSize / 0x20000`), and publishes that many GICC entries even if the FDT CPU nodes collapse to one entry (for example when every vCPU reports the same MPIDR).
2. Fills every GICC with its own `GICRBaseAddress` (`GICR_BASE + i * 0x20000`) instead of leaving it zero.
3. Iterates `/cpus` compatible direct children directly for CPU parsing, efficiency classes and `cpu-map` phandle lookup.
4. Treats `cpu-map`/PPTT failure as non-fatal: MADT still contains all GICC entries when CPU topology cannot be described.

With 8 vCPUs and crosvm's GICR base `0x3FEF0000`, the expected console is `ArmObjGicCInfo[8/8]` with `GICRBaseAddress` values `0x3FEF0000, 0x3FF10000, ..., 0x3FFD0000`.

## Apply

The upstream `ArmGicCParser.c` uses CRLF line endings while this patch is LF. Normalize that file first, then apply from the EDK2 tree after the HyperWin/edk2-gunyah patches:

```sh
sed -i 's/\r$//' DynamicTablesPkg/Library/FdtHwInfoParserLib/Arm/Gic/ArmGicCParser.c
patch -p1 < firmware/gunyah-mt6991/multicore-gicc.patch
```

Rebuild the Gunyah firmware (`GunyahKernel-AARCH64 RELEASE_GCC`, `GUNYAH_EFI.fd`).

## Caveats

- Not validated on a physical iPA2575 or in QEMU; this is an unverified firmware experiment.
- The test8 single merged range `0x113000000/0x59000000` early exit and the `0xf0000000/0x7c000000` `0x50` bugcheck are separate app/GenieZone issues and are not addressed by this patch.
- If Windows still reports `INTERNAL_POWER_ERROR (0xA0)` after `[8/8]`, the remaining problem is PSCI `CPU_ON` context handling on GenieZone, not MADT.

## Physical iPA2575 validation (2026-12-22)

The R12 lab test package (`HyperWin-Lab-Test8-R12`, debug build, application id `dev.hyperwin.lab.timer5`) was exercised on a physical MediaTek iPA2575 / MT8799 device running Android 17 (`DPD2438D_A_17.2.13.1.W10`, SDK 37).

- Configuration: `8 cores`, `3 GB memory`, `3664 x 2064`, `debug.hyperwin.merge=1`.
- Windows 11 ARM64 booted to the desktop. Task Manager (Performance -> CPU) showed `MediaTek MT8799` with **8 logical processors** (`逻辑处理器: 8`), 8 cores, and Windows memory use of about `2.4/3.0 GB`; the VM remained up for more than 9 minutes with live audio/GPU/live data still updating.
- HyperWin marks from the successful run: `marks[12]=0xa7a6a5a4a3a2a1` (the 7 secondary cores reached the R12 trampoline), `marks[14]=0x1015212`, `marks[15]=0x214994`, `marks[16]=0x355498`, `marks[19]=0xe07c8000675a00`.
- Earlier tests in the session: `1 core / 3 GB` reached the desktop; `4 cores / 3 GB` reached the Windows welcome screen and desktop; `8 cores / 3 GB` reached the desktop and Task Manager confirmed 8 logical processors. An earlier 8-core/3GB attempt had once hit `KMODE_EXCEPTION_NOT_HANDLED (0x1E)`, but it did not reproduce after the successful 1-core and 4-core runs; stability is still being observed.
- Still failing on this Android 17 build: `3.5 GB`, `4 GB`, and `5 GB` configurations cause crosvm to exit with status 1 in about 20-25 ms; `3 GB` with `debug.hyperwin.merge=0` also fails. Force-stopping background apps did not help, so this is not a simple OOM. The likely area is GenieZone/crosvm handling of the multiple file-backed memory ranges or the single merged range when guest RAM passes the 3 GB layout, but crosvm stderr and kernel logs are unavailable to an unprivileged shell, so the exact kernel-side error is not confirmed.

Important: this is validation of the R12 test package (which includes its own R12 PSCI `CPU_ON` workaround), not direct validation of the EDK2 `multicore-gicc.patch` artifact in this directory. The patch remains an unverified experiment.
