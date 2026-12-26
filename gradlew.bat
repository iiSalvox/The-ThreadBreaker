@echo off
setlocal EnableExtensions

set "GRADLE_VERSION=9.7.1"
set "GRADLE_ROOT=%USERPROFILE%\.gradle\threadbreaker"
set "GRADLE_HOME=%GRADLE_ROOT%\gradle-%GRADLE_VERSION%"
set "GRADLE_EXE=%GRADLE_HOME%\bin\gradle.bat"

if not exist "%GRADLE_EXE%" (
    echo [ThreadBreaker] Gradle %GRADLE_VERSION% no esta instalado. Descargando...
    powershell -NoLogo -NoProfile -ExecutionPolicy Bypass -Command ^
      "$ErrorActionPreference = 'Stop';" ^
      "$version = '%GRADLE_VERSION%';" ^
      "$root = Join-Path $env:USERPROFILE '.gradle\threadbreaker';" ^
      "$zip = Join-Path $env:TEMP ('gradle-' + $version + '-bin.zip');" ^
      "$url = 'https://services.gradle.org/distributions/gradle-' + $version + '-bin.zip';" ^
      "New-Item -ItemType Directory -Force -Path $root | Out-Null;" ^
      "Invoke-WebRequest -Uri $url -OutFile $zip;" ^
      "Expand-Archive -LiteralPath $zip -DestinationPath $root -Force;" ^
      "Remove-Item -LiteralPath $zip -Force"
    if errorlevel 1 (
        echo [ERROR] No se pudo descargar o extraer Gradle.
        exit /b 1
    )
)

if not exist "%GRADLE_EXE%" (
    echo [ERROR] No se encontro gradle.bat en "%GRADLE_HOME%".
    exit /b 1
)

call "%GRADLE_EXE%" %*
exit /b %ERRORLEVEL%
