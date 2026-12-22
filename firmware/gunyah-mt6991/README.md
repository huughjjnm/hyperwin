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
