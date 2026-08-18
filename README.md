# Sign PDF v2

A lightweight Android app for signing PDFs locally with saved signature images.

## Features

- Multi-page PDF navigation
- Sign any page
- Drag signature
- Pinch to resize
- Two-finger rotation
- Multiple signed pages
- Saved local signature library
- Automatic white-background removal for imported signatures
- Original PDF is not modified
- Export adds the signature to the existing PDF instead of rasterizing every page
- Share signed PDF from Android

## PDF preservation

The export path uses PdfBox-Android, an Android port of Apache PDFBox, to load the existing document and append the signature image to the selected page. This is substantially better than the earlier rasterized exporter because the original page content and selectable text are retained much more faithfully.

PdfBox-Android is Apache-2.0 licensed and its published Android artifact is `com.tom-roush:pdfbox-android:2.0.27.0`.

## Build

The repo contains `.github/workflows/build-apk.yml`, so GitHub can build a debug APK in the cloud without Android Studio installed locally.

See `GET-APK-WITHOUT-ANDROID-STUDIO.md` for the exact click-by-click route.
