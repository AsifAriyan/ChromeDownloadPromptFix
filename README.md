# Chrome Download Prompt Fix

An LSPosed module for Google Chrome (`com.android.chrome`) on Android that hides the repetitive **"Download from this site? Make sure you trust..."** confirmation popup while keeping **Safe Browsing** and real dangerous/malware download warnings active.

## What It Does

When downloading `.apk` files or files from uncommon sites in Chrome with Safe Browsing enabled, Chrome displays a non-dangerous trust confirmation dialog:

> **Download from this site?**
> Make sure you trust `<domain>`
> `[Cancel]` `[Download]`

This module intercepts only that non-dangerous confirmation (`isDangerous == false`) and automatically confirms it, so your download proceeds without interruption. Real Safe Browsing warnings for malicious or dangerous files (`isDangerous == true`) are **not** suppressed and continue to appear normally.

## How It Works

1. Hooks `Activity.onCreate` in `com.android.chrome` to obtain the `split_chrome.apk` classloader (since Chrome uses `isolatedSplits="true"`).
2. Hooks Chrome's non-dangerous download dialog method (`z == false`) and invokes `Callback.onResult(1)` ("Download") before the modal dialog is shown.
3. Includes a version-resilient fallback on `org.chromium.chrome.browser.download.DangerousDownloadDialogBridge.showDialog` in case obfuscated class names change across Chrome updates.

## Installation & Usage

1. Download and install `ChromeDownloadPromptFix-v1.0.apk` from [Releases](https://github.com/AsifAriyan/ChromeDownloadPromptFix/releases).
2. Open **LSPosed Manager** → **Modules** → enable **Chrome Download Prompt Fix**.
3. Ensure **Chrome** (`com.android.chrome`) is selected in the module scope.
4. Force-stop **Chrome** and reopen it.

## Scope

- `com.android.chrome`
