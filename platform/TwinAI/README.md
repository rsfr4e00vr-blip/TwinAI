# TwinAI OS platform integration

This directory is the first AOSP integration layer for turning TwinAI from a normal APK into a
privileged system application in a custom Android image. It is **not a flashable firmware image**.

## What this enables

- Install TwinAI under `/system/priv-app/TwinAI` instead of as an ordinary user APK.
- Sign the imported APK with the Android platform certificate during an AOSP build.
- Allowlist only the privileged permissions explicitly requested by TwinAI.
- Create a clean place for future device-specific system services and product overlays.

## Build integration

1. Build the TwinAI APK from the Gradle project and copy the resulting APK to this directory as
   `TwinAI.apk`.
2. Add this directory to the device/product makefile or product package list:
   `PRODUCT_PACKAGES += TwinAI`.
3. Ensure the product includes the permission XML under `/system/etc/permissions`.
4. Build the AOSP image for the exact device codename and its supported Android branch.
5. Verify package signing, privileged permission grants, SELinux denials, boot, recovery and OTA
   before installing on a physical device.

The APK must be signed with the platform certificate used by the target ROM. Do not use
`presigned: true` for a locally debug-signed APK.

## Device-specific work still required

AOSP cannot be built into a safe flashable image from an APK alone. The exact phone needs:
- an unlockable bootloader and a documented recovery/restore path;
- the correct device tree, kernel source/configuration and vendor blobs;
- matching AOSP branch and proprietary firmware interfaces;
- partition layout, AVB/vbmeta and signing configuration;
- device-specific SELinux policy and power/audio/camera/Wi-Fi integration.

Do not flash a generic image or change bootloader/AVB partitions based on this scaffold. A wrong
image can erase data or leave the phone unable to boot.

## Privilege boundary

The permission allowlist is deliberately narrow. Privileged permissions are not a magical
"root everything" switch: each operation still needs a correct platform API, system service,
SELinux permission and explicit user-facing confirmation where it can disrupt the device.

TwinAI's accessibility bridge remains the cross-app UI automation path. System-only actions
must be implemented through a reviewed system service, not by silently bypassing Android security.
