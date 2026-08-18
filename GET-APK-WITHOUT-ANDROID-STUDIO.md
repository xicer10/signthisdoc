# Get the APK without installing Android Studio

This project includes a GitHub Actions workflow that builds the APK for you in the cloud.

1. Create a free GitHub account at github.com.
2. Create a new empty repository, e.g. `SignPDF`.
3. Upload the **contents of this folder** to that repository (not the ZIP file itself).
4. Open the repository's **Actions** tab.
5. Open **Build Android APK**. GitHub will run the build automatically.
6. When it finishes, open the completed run and find **Artifacts**.
7. Download `SignPDF-debug-apk` and extract it.
8. On your Android phone, open `app-debug.apk` and install it.

The APK is a debug APK intended for personal use/testing. Android may ask you to allow installation from that source.

The workflow uses Java 17, Android SDK 35 and Gradle 8.7. Android Gradle Plugin 8.6 requires Gradle 8.7, according to Android's compatibility documentation.
