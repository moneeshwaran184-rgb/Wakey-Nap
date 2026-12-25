@echo off
setlocal
cd /d "%~dp0"
if not defined JAVA_HOME if exist "%ProgramFiles%\Android\Android Studio\jbr\bin\java.exe" set "JAVA_HOME=%ProgramFiles%\Android\Android Studio\jbr"
echo Building WakeStop 1.1. First build requires internet and Android SDK 36.
call gradlew.bat --no-daemon testDebugUnitTest lintRelease assembleQa bundleRelease
if errorlevel 1 (
  echo BUILD FAILED. Copy the error output when asking for help.
  pause
  exit /b 1
)
echo QA APK: app\build\outputs\apk\qa\app-qa.apk
echo Release bundle: app\build\outputs\bundle\release\app-release.aab
echo QA uses a separate package and a development signing key. Do not publish it.
echo Sign the release bundle using your own key in Android Studio before Play submission.
pause
