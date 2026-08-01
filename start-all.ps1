[CmdletBinding()]
param()

$ErrorActionPreference = "Stop"
$projectRoot = $PSScriptRoot
$logsDirectory = Join-Path $projectRoot "data\logs"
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

function Wait-ForListener {
    param(
        [Parameter(Mandatory = $true)][int]$Port,
        [int]$TimeoutSeconds = 60
    )

    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    do {
        $processId = Get-ListenerProcessId -Port $Port
        if ($null -ne $processId) {
            return $processId
        }
        Start-Sleep -Milliseconds 500
    } while ((Get-Date) -lt $deadline)

    throw "Service did not listen on port $Port within $TimeoutSeconds seconds. Check data\logs."
}

function Get-ProcessCommandLine {
    param([Parameter(Mandatory = $true)][int]$ProcessId)

    try {
        return (Get-CimInstance Win32_Process -Filter "ProcessId=$ProcessId").CommandLine
    } catch {
        return $null
    }
}

function Resolve-CommandPath {
    param(
        [Parameter(Mandatory = $true)][string[]]$Candidates,
        [Parameter(Mandatory = $true)][string]$DisplayName
    )

    foreach ($candidate in $Candidates) {
        if ([System.IO.Path]::IsPathRooted($candidate) -and (Test-Path -LiteralPath $candidate)) {
            return (Resolve-Path -LiteralPath $candidate).Path
        }
        $command = Get-Command $candidate -ErrorAction SilentlyContinue
        if ($null -ne $command) {
            return $command.Source
        }
    }
    throw "$DisplayName was not found. Install it and configure PATH first."
}

function Start-ProjectService {
    param(
        [Parameter(Mandatory = $true)][string]$Name,
        [Parameter(Mandatory = $true)][int]$Port,
        [Parameter(Mandatory = $true)][string]$FilePath,
        [string[]]$ArgumentList = @(),
        [Parameter(Mandatory = $true)][string]$WorkingDirectory,
        [Parameter(Mandatory = $true)][string]$LogPrefix,
        [Parameter(Mandatory = $true)][string]$ExpectedProcessName
    )

    $existingProcessId = Get-ListenerProcessId -Port $Port
    if ($null -ne $existingProcessId) {
        $existingProcess = Get-Process -Id $existingProcessId -ErrorAction SilentlyContinue
        $commandLine = Get-ProcessCommandLine -ProcessId $existingProcessId
        $belongsToProject = $null -ne $commandLine -and
            $commandLine.IndexOf($projectRoot, [StringComparison]::OrdinalIgnoreCase) -ge 0
        $matchesExpectedName = $null -ne $existingProcess -and $existingProcess.ProcessName.Equals(
            $ExpectedProcessName,
            [StringComparison]::OrdinalIgnoreCase)
        if (-not $matchesExpectedName -or -not $belongsToProject) {
            throw "Port $Port is occupied by a process outside this project. PID=$existingProcessId."
        }
        Write-Host "[$Name] already running on port $Port. PID=$existingProcessId" -ForegroundColor Yellow
        return $existingProcessId
    }

    $standardOutput = Join-Path $logsDirectory "$LogPrefix.out.log"
    $standardError = Join-Path $logsDirectory "$LogPrefix.err.log"
    Start-Process `
        -FilePath $FilePath `
        -ArgumentList $ArgumentList `
        -WorkingDirectory $WorkingDirectory `
        -WindowStyle Hidden `
        -RedirectStandardOutput $standardOutput `
        -RedirectStandardError $standardError | Out-Null

    $listenerProcessId = Wait-ForListener -Port $Port
    Write-Host "[$Name] started. Port=$Port, PID=$listenerProcessId" -ForegroundColor Green
    return $listenerProcessId
}

New-Item -ItemType Directory -Path $logsDirectory -Force | Out-Null

$pythonExecutable = Join-Path $projectRoot "python\.venv\Scripts\python.exe"
$pythonScript = Join-Path $projectRoot "python\search_server.py"
if (-not (Test-Path -LiteralPath $pythonExecutable)) {
    throw "Python virtual environment does not exist: $pythonExecutable"
}
if (-not (Test-Path -LiteralPath $pythonScript)) {
    throw "Python server script does not exist: $pythonScript"
}

$javaExecutable = Resolve-CommandPath `
    -Candidates @("D:\jdk-17lujing\bin\java.exe", "java.exe") `
    -DisplayName "Java 17"
$jarPath = Join-Path $projectRoot "target\search-engine-0.0.1-SNAPSHOT.jar"
if (-not (Test-Path -LiteralPath $jarPath)) {
    throw "Java jar does not exist. Run .\mvnw.cmd -DskipTests package first."
}

$npmExecutable = Resolve-CommandPath -Candidates @("npm.cmd") -DisplayName "Node.js/npm"
$frontDirectory = Join-Path $projectRoot "front"
if (-not (Test-Path -LiteralPath (Join-Path $frontDirectory "node_modules"))) {
    throw "Frontend dependencies do not exist. Run npm install in the front directory first."
}

$pythonProcessId = Start-ProjectService `
    -Name "Python semantic service" `
    -Port 8080 `
    -FilePath $pythonExecutable `
    -ArgumentList @($pythonScript) `
    -WorkingDirectory (Join-Path $projectRoot "python") `
    -LogPrefix "python" `
    -ExpectedProcessName "python"

$javaProcessId = Start-ProjectService `
    -Name "Java search service" `
    -Port 8081 `
    -FilePath $javaExecutable `
    -ArgumentList @("-jar", $jarPath) `
    -WorkingDirectory $projectRoot `
    -LogPrefix "java" `
    -ExpectedProcessName "java"

$frontProcessId = Start-ProjectService `
    -Name "Frontend service" `
    -Port 3000 `
    -FilePath $npmExecutable `
    -ArgumentList @("run", "dev", "--", "--host", "0.0.0.0") `
    -WorkingDirectory $frontDirectory `
    -LogPrefix "front" `
    -ExpectedProcessName "node"

$state = [ordered]@{
    projectRoot = $projectRoot
    startedAt = (Get-Date).ToString("o")
    services = [ordered]@{
        python = [ordered]@{ port = 8080; processId = $pythonProcessId }
        java = [ordered]@{ port = 8081; processId = $javaProcessId }
        front = [ordered]@{ port = 3000; processId = $frontProcessId }
    }
}
$state | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath $stateFile -Encoding UTF8

Write-Host ""
Write-Host "All services are ready:" -ForegroundColor Cyan
Write-Host "Frontend: http://localhost:3000"
Write-Host "Java:   http://localhost:8081/search?query=Java"
Write-Host "Python: http://localhost:8080/health"
Write-Host "Logs:    $logsDirectory"
