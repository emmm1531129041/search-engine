[CmdletBinding()]
param()

$ErrorActionPreference = "Stop"
$projectRoot = $PSScriptRoot
$stateFile = Join-Path $projectRoot "data\search-engine-processes.json"

function Get-ListenerProcessId {
    param([Parameter(Mandatory = $true)][int]$Port)

    $pattern = "^\s*TCP\s+\S+:$Port\s+\S+\s+LISTENING\s+(\d+)\s*$"
    foreach ($line in (& netstat -ano)) {
        if ($line -match $pattern) {
            return [int]$Matches[1]
        }
    }
    return $null
}

function Get-ProcessCommandLine {
    param([Parameter(Mandatory = $true)][int]$ProcessId)

    try {
        return (Get-CimInstance Win32_Process -Filter "ProcessId=$ProcessId").CommandLine
    } catch {
        return $null
    }
}

function Stop-ProjectService {
    param(
        [Parameter(Mandatory = $true)][string]$Name,
        [Parameter(Mandatory = $true)][int]$Port,
        [Parameter(Mandatory = $true)][string]$ExpectedProcessName,
        [AllowNull()][Nullable[int]]$RecordedProcessId
    )

    $listenerProcessId = Get-ListenerProcessId -Port $Port
    if ($null -eq $listenerProcessId) {
        Write-Host "[$Name] is not running." -ForegroundColor DarkGray
        return
    }

    $process = Get-Process -Id $listenerProcessId -ErrorAction SilentlyContinue
    if ($null -eq $process) {
        Write-Warning "[$Name] cannot read PID=$listenerProcessId. It was not stopped."
        return
    }

    $commandLine = Get-ProcessCommandLine -ProcessId $listenerProcessId
    $belongsToProject = $null -ne $commandLine -and
        $commandLine.IndexOf($projectRoot, [StringComparison]::OrdinalIgnoreCase) -ge 0
    $matchesRecordedProcess = $null -ne $RecordedProcessId -and
        $listenerProcessId -eq $RecordedProcessId
    $matchesExpectedName = $process.ProcessName.Equals(
        $ExpectedProcessName,
        [StringComparison]::OrdinalIgnoreCase)

    if (-not $matchesExpectedName -or (-not $belongsToProject -and -not $matchesRecordedProcess)) {
        Write-Warning "[$Name] port $Port belongs to a process outside this project. PID=$listenerProcessId was not stopped."
        return
    }

    Stop-Process -Id $listenerProcessId
    try {
        Wait-Process -Id $listenerProcessId -Timeout 10 -ErrorAction Stop
    } catch {
        if (Get-Process -Id $listenerProcessId -ErrorAction SilentlyContinue) {
            Write-Warning "[$Name] PID=$listenerProcessId did not exit within 10 seconds."
            return
        }
    }
    Write-Host "[$Name] stopped. PID=$listenerProcessId" -ForegroundColor Green
}

$recorded = $null
if (Test-Path -LiteralPath $stateFile) {
    try {
        $recorded = Get-Content -Raw -LiteralPath $stateFile | ConvertFrom-Json
    } catch {
        Write-Warning "The process state file is invalid. Services will be checked by port and project path."
    }
}

Stop-ProjectService `
    -Name "Frontend service" `
    -Port 3000 `
    -ExpectedProcessName "node" `
    -RecordedProcessId $recorded.services.front.processId
Stop-ProjectService `
    -Name "Java search service" `
    -Port 8081 `
    -ExpectedProcessName "java" `
    -RecordedProcessId $recorded.services.java.processId
Stop-ProjectService `
    -Name "Python semantic service" `
    -Port 8080 `
    -ExpectedProcessName "python" `
    -RecordedProcessId $recorded.services.python.processId

if (Test-Path -LiteralPath $stateFile) {
    Remove-Item -LiteralPath $stateFile
}
Write-Host "Project service stop operation completed." -ForegroundColor Cyan
