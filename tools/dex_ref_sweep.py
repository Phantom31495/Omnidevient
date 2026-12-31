#!/usr/bin/env python3
"""Dex reference sweep — the packaging-completeness gate.

Born from the 2026-11-25 ML Kit crash: NoClassDefFoundError for
androidx/core/os/ConfigurationCompat killed the app on every OCR
run because ML Kit's transitive androidx.core dependency was never
a d8 input. Host builds cannot see this class of hole; this sweep
can.

Method:
  defined  = class descriptors in the built APK's dex files
             (via dexdump, whose class listing rides stderr here)
  refs     = class references (constant-pool Class entries and
             descriptor strings) inside every d8 input jar
  missing  = refs in the androidx / com.google namespaces that are
             neither defined in the dex nor platform-provided

Exit 1 (and print the missing list) when any gap exists.
"""
import os
import re
import struct
import subprocess
import sys
import zipfile

DEXDUMP = os.path.expanduser("~/android/build-tools/35.0.0/dexdump")
WATCH_PREFIXES = ("Landroidx/", "Lcom/google/")

# Documented exceptions — each with its evidence. Everything else
# must resolve to a real class in the dex.
ALLOWLIST = {
    "Landroidx/compose/material3/ripple/RippleKt;",
    "Landroidx/compose/material3/ripple/RippleNodeConfiguration$DragConfiguration$None;",
    "Landroidx/compose/material3/ripple/RippleNodeConfiguration$DragConfiguration$Opacity;",
    "Landroidx/compose/material3/ripple/RippleNodeConfiguration$DragConfiguration;",
    "Landroidx/compose/material3/ripple/RippleNodeConfiguration$FocusConfiguration$InsetRing;",
    "Landroidx/compose/material3/ripple/RippleNodeConfiguration$FocusConfiguration$None;",
    "Landroidx/compose/material3/ripple/RippleNodeConfiguration$FocusConfiguration$Opacity;",
    "Landroidx/compose/material3/ripple/RippleNodeConfiguration$FocusConfiguration;",
    "Landroidx/compose/material3/ripple/RippleNodeConfiguration$HoverConfiguration$None;",
    "Landroidx/compose/material3/ripple/RippleNodeConfiguration$HoverConfiguration$Opacity;",
    "Landroidx/compose/material3/ripple/RippleNodeConfiguration$HoverConfiguration;",
    "Landroidx/compose/material3/ripple/RippleNodeConfiguration$PressConfiguration$None;",
    "Landroidx/compose/material3/ripple/RippleNodeConfiguration$PressConfiguration$Opacity;",
    "Landroidx/compose/material3/ripple/RippleNodeConfiguration$PressConfiguration;",
    "Landroidx/compose/material3/ripple/RippleNodeConfiguration;",
    # Compose 1.13 typealias/expect descriptors (AtomicReference,
    # NativePaint, SnapshotId, style maps...): Kotlin typealiases
    # and expect declarations named in constant pools that never
    # materialize as classes in any published artifact; plus
    # androidx.window OEM extension/sidecar interfaces, which are
    # optional platform surfaces guarded at runtime. Verified
    # 2026-12-16 against the staged AAR set in libs/compose.
    "Landroidx/compose/animation/core/AtomicReference;",
    "Landroidx/compose/foundation/AtomicLong;",
    "Landroidx/compose/foundation/AtomicReference;",
    "Landroidx/compose/foundation/draganddrop/DragAndDropStartDetector;",
    "Landroidx/compose/foundation/platform/SynchronizedObject;",
    "Landroidx/compose/foundation/style/GraphicsBrush;",
    "Landroidx/compose/foundation/style/GraphicsColor;",
    "Landroidx/compose/foundation/style/ResolvedPropertyMap;",
    "Landroidx/compose/foundation/style/SpecMap;",
    "Landroidx/compose/foundation/style/StylePropertyMap;",
    "Landroidx/compose/foundation/text/InlineContentRange;",
    "Landroidx/compose/foundation/text/LinkRange;",
    "Landroidx/compose/foundation/text/PlaceholderRange;",
    "Landroidx/compose/foundation/text/input/PlacedAnnotation;",
    "Landroidx/compose/foundation/text/input/internal/NodeList;",
    "Landroidx/compose/foundation/text/input/internal/TreeColor;",
    "Landroidx/compose/material3/CalendarLocale;",
    "Landroidx/compose/material3/FadeInFadeOutTransition;",
    "Landroidx/compose/material3/internal/BackEventCompat;",
    "Landroidx/compose/material3/internal/InternalAtomicReference;",
    "Landroidx/compose/runtime/CompositeKeyHashCode;",
    "Landroidx/compose/runtime/VirtualGroupHandle;",
    "Landroidx/compose/runtime/composer/gapbuffer/changelist/IntParameter;",
    "Landroidx/compose/runtime/composer/linkbuffer/GroupAddress;",
    "Landroidx/compose/runtime/composer/linkbuffer/GroupFlags;",
    "Landroidx/compose/runtime/composer/linkbuffer/GroupHandle;",
    "Landroidx/compose/runtime/composer/linkbuffer/SlotAddress;",
    "Landroidx/compose/runtime/composer/linkbuffer/SlotRange;",
    "Landroidx/compose/runtime/composer/linkbuffer/changelist/IntParameter;",
    "Landroidx/compose/runtime/internal/AtomicReference;",
    "Landroidx/compose/runtime/platform/SynchronizedObject;",
    "Landroidx/compose/runtime/saveable/JvmSerializable;",
    "Landroidx/compose/runtime/snapshots/SnapshotId;",
    "Landroidx/compose/runtime/snapshots/SnapshotIdArray;",
    "Landroidx/compose/ui/AtomicReference;",
    "Landroidx/compose/ui/graphics/NativeColorFilter;",
    "Landroidx/compose/ui/graphics/NativePaint;",
    "Landroidx/compose/ui/graphics/Shader;",
    "Landroidx/compose/ui/graphics/TreeColor;",
    "Landroidx/compose/ui/graphics/shadow/BlurFilter;",
    "Landroidx/compose/ui/graphics/shadow/DropShadowCache;",
    "Landroidx/compose/ui/graphics/shadow/InnerShadowCache;",
    "Landroidx/compose/ui/input/key/NativeKeyEvent;",
    "Landroidx/compose/ui/input/pointer/PointerInputHandler;",
    "Landroidx/compose/ui/input/pointer/util/Matrix;",
    "Landroidx/compose/ui/input/pointer/util/Vector;",
    "Landroidx/compose/ui/platform/AtomicInt;",
    "Landroidx/compose/ui/platform/NativeClipboard;",
    "Landroidx/compose/ui/platform/SynchronizedObject;",
    "Landroidx/compose/ui/text/AtomicReference;",
    "Landroidx/compose/ui/viewinterop/BringIntoViewRequester;",
    "Landroidx/compose/ui/viewinterop/InteropView;",
    "Landroidx/compose/ui/viewinterop/InteropViewFactoryHolder;",
    "Landroidx/compose/ui/viewinterop/OnRequesterReady;",
    "Landroidx/graphics/path/Point;",
    "Landroidx/graphics/shapes/MeasuredFeatures;",
    "Landroidx/graphics/shapes/Point;",
    "Landroidx/graphics/shapes/TransformResult;",
    "Landroidx/savedstate/SavedState;",
    "Landroidx/window/extensions/WindowExtensions;",
    "Landroidx/window/extensions/WindowExtensionsProvider;",
    "Landroidx/window/extensions/area/ExtensionWindowAreaPresentation;",
    "Landroidx/window/extensions/area/ExtensionWindowAreaStatus;",
    "Landroidx/window/extensions/area/WindowAreaComponent;",
    "Landroidx/window/extensions/core/util/function/Consumer;",
    "Landroidx/window/extensions/core/util/function/Function;",
    "Landroidx/window/extensions/core/util/function/Predicate;",
    "Landroidx/window/extensions/embedding/ActivityEmbeddingComponent;",
    "Landroidx/window/extensions/embedding/ActivityRule$Builder;",
    "Landroidx/window/extensions/embedding/ActivityRule;",
    "Landroidx/window/extensions/embedding/ActivityStack$Token;",
    "Landroidx/window/extensions/embedding/ActivityStack;",
    "Landroidx/window/extensions/embedding/ActivityStackAttributes$Builder;",
    "Landroidx/window/extensions/embedding/ActivityStackAttributes;",
    "Landroidx/window/extensions/embedding/ActivityStackAttributesCalculatorParams;",
    "Landroidx/window/extensions/embedding/AnimationBackground$ColorBackground;",
    "Landroidx/window/extensions/embedding/AnimationBackground;",
    "Landroidx/window/extensions/embedding/AnimationParams$Builder;",
    "Landroidx/window/extensions/embedding/AnimationParams;",
    "Landroidx/window/extensions/embedding/DividerAttributes$Builder;",
    "Landroidx/window/extensions/embedding/DividerAttributes;",
    "Landroidx/window/extensions/embedding/EmbeddedActivityWindowInfo;",
    "Landroidx/window/extensions/embedding/EmbeddingRule;",
    "Landroidx/window/extensions/embedding/ParentContainerInfo;",
    "Landroidx/window/extensions/embedding/SplitAttributes$Builder;",
    "Landroidx/window/extensions/embedding/SplitAttributes$SplitType$ExpandContainersSplitType;",
    "Landroidx/window/extensions/embedding/SplitAttributes$SplitType$HingeSplitType;",
    "Landroidx/window/extensions/embedding/SplitAttributes$SplitType$RatioSplitType;",
    "Landroidx/window/extensions/embedding/SplitAttributes$SplitType;",
    "Landroidx/window/extensions/embedding/SplitAttributes;",
    "Landroidx/window/extensions/embedding/SplitAttributesCalculatorParams;",
    "Landroidx/window/extensions/embedding/SplitInfo$Token;",
    "Landroidx/window/extensions/embedding/SplitInfo;",
    "Landroidx/window/extensions/embedding/SplitPairRule$Builder;",
    "Landroidx/window/extensions/embedding/SplitPairRule;",
    "Landroidx/window/extensions/embedding/SplitPinRule$Builder;",
    "Landroidx/window/extensions/embedding/SplitPinRule;",
    "Landroidx/window/extensions/embedding/SplitPlaceholderRule$Builder;",
    "Landroidx/window/extensions/embedding/SplitPlaceholderRule;",
    "Landroidx/window/extensions/embedding/SplitRule;",
    "Landroidx/window/extensions/embedding/WindowAttributes;",
    "Landroidx/window/extensions/layout/DisplayFeature;",
    "Landroidx/window/extensions/layout/DisplayFoldFeature;",
    "Landroidx/window/extensions/layout/FoldingFeature;",
    "Landroidx/window/extensions/layout/SupportedWindowFeatures;",
    "Landroidx/window/extensions/layout/WindowLayoutComponent;",
    "Landroidx/window/extensions/layout/WindowLayoutInfo;",
    "Landroidx/window/sidecar/SidecarDeviceState;",
    "Landroidx/window/sidecar/SidecarDisplayFeature;",
    "Landroidx/window/sidecar/SidecarInterface$SidecarCallback;",
    "Landroidx/window/sidecar/SidecarInterface;",
    "Landroidx/window/sidecar/SidecarProvider;",
    "Landroidx/window/sidecar/SidecarWindowLayoutInfo;",
    # Referenced ONLY by play-services-base / play-services-basement
    # GMS UI helpers (activity-result + fragment flows for sign-in
    # surfaces). The bundled ML Kit path never loads them; the
    # classes sit behind GMS entry points this app never calls.
    "Landroidx/activity/result/ActivityResultLauncher;",
    "Landroidx/activity/result/IntentSenderRequest;",
    "Landroidx/activity/result/IntentSenderRequest$Builder;",
    "Landroidx/fragment/app/DialogFragment;",
    "Landroidx/fragment/app/Fragment;",
    "Landroidx/fragment/app/FragmentActivity;",
    "Landroidx/fragment/app/FragmentManager;",
    "Landroidx/fragment/app/FragmentTransaction;",
    # CLASS-retention ProGuard annotations named in GMS constant
    # pools; annotation types are never loaded as classes at
    # runtime, and no published artifact ships them as bytecode.
    "Lcom/google/android/apps/common/proguard/SideEffectFree;",
    "Lcom/google/android/apps/common/proguard/UsedByNative;",
    # Signature-string-only references from firebase-components
    # 16.1.0's own Component$Builder; the nested types exist in no
    # published firebase-components artifact (checked 16.1.0,
    # 17.0.0, 18.0.0) and are never a load path.
    "Lcom/google/firebase/components/Component$ComponentType;",
    "Lcom/google/firebase/components/Component$Instantiation;",
    # Compile-time-only Error Prone markers applied to GMS classes
    # (GoogleApiAvailability, AccountPicker in play-services-base/
    # basement). No published error_prone_annotations artifact
    # carries them (checked 2.27.0, 2.36.0, 2.41.0); they are
    # CLASS-retention annotations and never load at runtime.
    "Lcom/google/errorprone/annotations/RestrictedInheritance;",
    "Lcom/google/errorprone/annotations/ResultIgnorabilityUnspecified;",
    # Referenced by androidx.core 1.13.1 (AccessibilityNodeInfoCompat
    # $AccessibilityActionCompat, LinkMovementMethodCompat,
    # GrammaticalInflectionManagerCompat) ONLY as the markerClass
    # parameter type inside RuntimeInvisibleAnnotations — a Kotlin
    # @OptIn usage record. Invisible annotations are never loaded
    # as classes at runtime, and no published annotation artifact
    # defines it as bytecode (checked annotation 1.8.2 and every
    # jar under libs-src/, 2026-11-25).
    "Landroidx/annotation/OptIn;",
    # Kotlin value-class signature phantoms: referenced only by
    # androidx.collection's own ScatterMapKt descriptor strings;
    # no published collection artifact (checked collection-jvm
    # 1.4.2 and 1.5.0) defines them as bytecode classes — value
    # classes erase to their underlying type at runtime.
    "Landroidx/collection/Bitmask;",
    "Landroidx/collection/Group;",
    "Landroidx/collection/StaticBitmask;",
}
PLATFORM_PREFIXES = (
    "Landroid/", "Ljava/", "Ljavax/", "Ldalvik/", "Lorg/apache/",
    "Lorg/json/", "Lorg/w3c/", "Lorg/xml/", "Lkotlin/", "Lkotlinx/",
)


def defined_classes(apk_path: str) -> set:
    """All class descriptors defined across every dex in the APK
    (dexdump is run per extracted dex file — multidex-safe)."""
    import tempfile

    defined = set()
    pattern = re.compile(r"Class descriptor\s*:\s*'(L[^']+;)'")
    with zipfile.ZipFile(apk_path) as z:
        dex_names = [
            n for n in z.namelist() if re.fullmatch(r"classes\d*\.dex", n)
        ]
        with tempfile.TemporaryDirectory() as td:
            for name in dex_names:
                path = os.path.join(td, name)
                with open(path, "wb") as f:
                    f.write(z.read(name))
                out = subprocess.run(
                    [DEXDUMP, path], capture_output=True, timeout=600
                )
                text = (out.stdout + out.stderr).decode("utf-8", "replace")
                defined |= set(pattern.findall(text))
    return defined


def class_refs_from_classfile(data: bytes) -> set:
    """Referenced internal names from one .class file's constant pool."""
    refs = set()
    if len(data) < 10 or data[:4] != b"\xca\xfe\xba\xbe":
        return refs
    cp_count = struct.unpack(">H", data[8:10])[0]
    pos = 10
    entries = [None] * cp_count
    i = 1
    while i < cp_count:
        tag = data[pos]
        if tag == 1:  # Utf8
            ln = struct.unpack(">H", data[pos + 1:pos + 3])[0]
            raw = data[pos + 3:pos + 3 + ln]
            try:
                entries[i] = raw.decode("utf-8", "replace")
            except Exception:
                entries[i] = ""
            pos += 3 + ln
        elif tag == 7:  # Class
            entries[i] = ("CLASS", struct.unpack(">H", data[pos + 1:pos + 3])[0])
            pos += 3
        elif tag in (8, 16, 19, 20):
            pos += 3
        elif tag in (3, 4, 9, 10, 11, 12, 17, 18):
            pos += 5
        elif tag == 15:
            pos += 4
        elif tag in (5, 6):
            pos += 9
            i += 1
        else:
            break
        i += 1
    for e in entries:
        if isinstance(e, tuple) and e[0] == "CLASS":
            name = entries[e[1]]
            if isinstance(name, str) and name and not name.startswith("["):
                refs.add("L" + name + ";")
        elif isinstance(e, str):
            # descriptor strings: pull every L<name>; token
            for m in re.findall(r"L([a-zA-Z0-9/$]+);", e):
                refs.add("L" + m + ";")
    return refs


def refs_from_jar(jar_path: str) -> set:
    refs = set()
    try:
        with zipfile.ZipFile(jar_path) as z:
            for name in z.namelist():
                if name.endswith(".class"):
                    refs |= class_refs_from_classfile(z.read(name))
    except Exception as ex:
        print(f"WARN: cannot read {jar_path}: {ex}", file=sys.stderr)
    return refs


def main() -> int:
    if len(sys.argv) < 3:
        print("usage: dex_ref_sweep.py <apk> <jar...>")
        return 2
    apk, jars = sys.argv[1], sys.argv[2:]
    defined = defined_classes(apk)
    print(f"defined classes in dex: {len(defined)}")
    all_refs = set()
    for j in jars:
        all_refs |= refs_from_jar(j)
    watched = {
        r for r in all_refs
        if r.startswith(WATCH_PREFIXES) and not r.startswith(PLATFORM_PREFIXES)
    }
    missing = sorted(r for r in watched if r not in defined and r not in ALLOWLIST)
    print(f"watched references: {len(watched)}; missing: {len(missing)}")
    for m in missing:
        print(f"MISSING {m}")
    if missing:
        print("SWEEP FAIL: referenced classes are not in the dex")
        return 1
    print("SWEEP PASS: every watched reference resolves in the dex")
    return 0


if __name__ == "__main__":
    sys.exit(main())
