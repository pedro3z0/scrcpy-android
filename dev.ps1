<#
.SYNOPSIS
    Task runner for scrcpy-android.
.DESCRIPTION
    Automates submodule initialization, native server compilation, and application builds.
#>

param(
    [Parameter(Mandatory=$false, Position=0)]
    [ValidateSet("init", "update", "build-server", "build-app", "run", "help")]
    [string]$Action = "help"
)

function Write-Header([string]$Text) {
    Write-Host "`n=== $Text ===" -ForegroundColor Cyan
}

function Write-Success([string]$Text) {
    Write-Host "[SUCCESS] $Text" -ForegroundColor Green
}

function Write-Error-Custom([string]$Text) {
    Write-Host "[ERROR] $Text" -ForegroundColor Red
}

switch ($Action) {
    "init" {
        Write-Header "Initializing Git Submodules..."
        git submodule update --init --recursive
        if ($LASTEXITCODE -eq 0) {
            Write-Success "Submodules initialized successfully."
        } else {
            Write-Error-Custom "Failed to initialize submodules."
        }
    }

    "update" {
        Write-Header "Updating scrcpy submodule to the latest upstream master..."
        git submodule update --remote scrcpy
        if ($LASTEXITCODE -eq 0) {
            Write-Success "scrcpy updated. Rebuild the server with: .\dev.ps1 build-server"
        } else {
            Write-Error-Custom "Failed to update the scrcpy submodule."
        }
    }

    "build-server" {
        Write-Header "Compiling Native scrcpy-server from source..."
        .\gradlew :app:syncScrcpyServer -PbuildServer=true
        if ($LASTEXITCODE -eq 0) {
            Write-Success "scrcpy-server compiled and synced to assets."
        } else {
            Write-Error-Custom "Compilation failed."
        }
    }

    "build-app" {
        Write-Header "Building Client Android Application..."
        .\gradlew assembleDebug
        if ($LASTEXITCODE -eq 0) {
            Write-Success "Client application compiled. APK generated at app/build/outputs/apk/debug/app-debug.apk"
        } else {
            Write-Error-Custom "Application compilation failed."
        }
    }

    "run" {
        Write-Header "Building, Installing, and Launching Application on connected device..."
        .\gradlew installDebug
        if ($LASTEXITCODE -eq 0) {
            Write-Header "Launching main mirroring activity..."
            adb shell am start -n "app.p3dr0.scrcpyclient/app.p3dr0.scrcpyclient.MainActivity"
            Write-Success "Launched successfully."
        } else {
            Write-Error-Custom "Build or install failed. Check if a device is connected via ADB."
        }
    }

    "help" {
        Write-Host "`nTask Runner for scrcpy-android" -ForegroundColor White
        Write-Host "Usage: .\dev.ps1 <action>`n" -ForegroundColor Yellow
        Write-Host "Actions:" -ForegroundColor White
        Write-Host "  init          - Initialize and download the native scrcpy git submodules recursively."
        Write-Host "  update        - Update the scrcpy submodule to the latest upstream master."
        Write-Host "  build-server  - Natively compiles the Genymobile scrcpy-server jar from source and copies it to assets."
        Write-Host "  build-app     - Assembles the client Android app debug APK."
        Write-Host "  run           - Assembles, installs, and launches the app on a connected Android device."
        Write-Host "  help          - Display this help message."
    }
}

