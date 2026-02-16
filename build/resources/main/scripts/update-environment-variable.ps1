param(
    [Parameter(Mandatory=$true)]
    [string]$UserName,
    
    [Parameter(Mandatory=$true)]
    [string]$VarName,
    
    [Parameter(Mandatory=$true)]
    [string]$VarValue
)

# PowerShell script to update user environment variable with MAC address
# This script must be run with Administrator privileges
# 
# Parameters:
#   $UserName - The username to update environment variable for
#   $VarName  - The environment variable name (e.g., REMOTECLIENT_MAC)
#   $VarValue - The environment variable value (e.g., MAC address)

Write-Host "Starting environment variable update for user: $UserName" -ForegroundColor Yellow
Write-Host "Variable: $VarName = $VarValue" -ForegroundColor Yellow

try {
    # Check if running as administrator
    $currentUser = [Security.Principal.WindowsIdentity]::GetCurrent()
    $principal = New-Object Security.Principal.WindowsPrincipal($currentUser)
    $isAdmin = $principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)
    
    Write-Host "Current user: $($currentUser.Name)"
    Write-Host "Running as Administrator: $isAdmin"
    
    if (-not $isAdmin) {
        Write-Error "======================================"
        Write-Error "PRIVILEGE ERROR / YETKI HATASI"
        Write-Error "======================================"
        Write-Error "This script must be run as Administrator!"
        Write-Error "Bu script yonetici (Administrator) olarak calistirilmalidir!"
        Write-Error ""
        Write-Error "SOLUTION: Run TC Agent service with LocalSystem account:"
        Write-Error "COZUM: TC Agent servisini LocalSystem hesabiyla calistirin:"
        Write-Error "sc config TC-Agent obj= LocalSystem"
        Write-Error "======================================"
        exit 1
    }
    
    Write-Host "[OK] Administrator privileges confirmed / Administrator yetkisi dogrulandi" -ForegroundColor Green
    
    # Note: User must have logged in at least once for NTUSER.DAT to exist
    # If not, user should log in once first.
    
    # 1) Find user SID and profile path
    $sid = (New-Object System.Security.Principal.NTAccount($UserName)).Translate([System.Security.Principal.SecurityIdentifier]).Value
    $profKey = "HKLM:\SOFTWARE\Microsoft\Windows NT\CurrentVersion\ProfileList\$sid"
    $profilePath = (Get-ItemProperty $profKey -Name ProfileImagePath).ProfileImagePath
    $ntuser = Join-Path $profilePath 'NTUSER.DAT'
    
    if (-not (Test-Path $ntuser)) {
        throw "Profile file not found: $ntuser ($UserName must log in at least once / $UserName en az bir kez oturum acmali)"
    }
    
    Write-Host "[OK] User profile found: $profilePath" -ForegroundColor Green
    
    # 2) Check if hive is already loaded (it will be if user is active)
    $hkuSidPath = "Registry::HKEY_USERS\$sid"
    $weLoaded = $false
    if (-not (Test-Path $hkuSidPath)) {
        Write-Host "Loading user registry hive..." -ForegroundColor Yellow
        & reg.exe load "HKU\$sid" "$ntuser" | Out-Null
        if ($LASTEXITCODE -ne 0) {
            throw "Failed to load user registry hive with exit code: $LASTEXITCODE"
        }
        $weLoaded = $true
        } else {
            Write-Host "[OK] User registry hive already loaded" -ForegroundColor Green
        }
    
    # 3) Write to HKU\<SID>\Environment
    $envKey = Join-Path $hkuSidPath 'Environment'
    if (-not (Test-Path $envKey)) { 
        Write-Host "Creating Environment registry key..." -ForegroundColor Yellow
        New-Item $envKey -Force | Out-Null 
    }
    
    New-ItemProperty -Path $envKey -Name $VarName -Value $VarValue -PropertyType String -Force | Out-Null
    Write-Host "[OK] Registry updated: $VarName = $VarValue written for user $UserName" -ForegroundColor Green
    
    # (Optional) Also update .env file in user's AppData
    $envFile = Join-Path $profilePath 'AppData\Roaming\client-info.env'
    Write-Host "Updating .env file: $envFile" -ForegroundColor Yellow
    
    if (Test-Path $envFile) {
        $c = Get-Content $envFile -Raw
        $c = if ($c -match "(?m)^\s*$VarName=") { 
            [Regex]::Replace($c,"(?m)^\s*$VarName=.*$","$VarName=$VarValue") 
        } else { 
            ($c.TrimEnd() + "`r`n$VarName=$VarValue") 
        }
        Set-Content $envFile $c -Encoding UTF8
    } else {
        # Create directory if it doesn't exist
        $envDir = Split-Path $envFile -Parent
        if (-not (Test-Path $envDir)) {
            New-Item $envDir -ItemType Directory -Force | Out-Null
        }
        Set-Content $envFile "$VarName=$VarValue" -Encoding UTF8
    }
    Write-Host "[OK] .env file updated: $envFile" -ForegroundColor Green
    
    # 4) Unload hive if we loaded it
    if ($weLoaded) {
        Write-Host "Unloading user registry hive..." -ForegroundColor Yellow
        & reg.exe unload "HKU\$sid" | Out-Null
        if ($LASTEXITCODE -ne 0) {
            Write-Warning "Failed to unload user registry hive with exit code: $LASTEXITCODE"
        }
    }
    
    Write-Host "[OK] Script completed successfully!" -ForegroundColor Green
    Write-Host "Environment variable '$VarName' has been set to '$VarValue' for user '$UserName'" -ForegroundColor Green
    exit 0
    
} catch {
    Write-Error "Script execution failed: $($_.Exception.Message)"
    Write-Error "Stack trace: $($_.Exception.StackTrace)"
    exit 1
}
