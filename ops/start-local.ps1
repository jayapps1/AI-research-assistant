param(
    [int]$Port = 8096,
    [string]$JavaHome = 'C:/Program Files/Eclipse Adoptium/jdk-21.0.12.101-hotspot',
    [ValidatePattern('^[A-Za-z0-9_-]+$')][string]$BuildName = "local-backend-$PID",
    [switch]$Offline,
    [switch]$SkipCompile
)
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
Set-Location -LiteralPath $projectRoot
if (-not (Test-Path -LiteralPath "$JavaHome/bin/java.exe")) { throw 'Set -JavaHome to a Java 21 or newer JDK.' }

# Reuse the IDE run environment in memory. Never print or persist credentials.
$ideFile = Join-Path $projectRoot '.idea/workspace.xml'
$configuration = $null
if (Test-Path -LiteralPath $ideFile) {
    [xml]$ide = Get-Content -LiteralPath $ideFile -Raw
    $configuration = @($ide.SelectNodes('//configuration')) | Where-Object {
        $_.SelectSingleNode('option[@name="MAIN_CLASS_NAME"][@value="com.researchassistant.ResearchAssistantApiApplication"]') -or
        $_.name -eq 'ResearchAssistantApiApplication'
    } | Select-Object -First 1
}
$previous = @{}
$launchPom = Join-Path $projectRoot "local-backend-$PID.pom.xml"
try {
    if ($configuration) {
        foreach ($item in $configuration.SelectNodes('envs/env')) {
            if (-not [Environment]::GetEnvironmentVariable($item.name, 'Process')) {
                $previous[$item.name] = [Environment]::GetEnvironmentVariable($item.name, 'Process')
                [Environment]::SetEnvironmentVariable($item.name, $item.value, 'Process')
            }
        }
    }
    if ([string]::IsNullOrWhiteSpace($env:OPENAI_API_KEY)) { throw 'OPENAI_API_KEY is missing from the process and IntelliJ run configuration. Configure it locally before starting.' }
    $previous['JAVA_HOME'] = $env:JAVA_HOME
    $env:JAVA_HOME = $JavaHome
    # Existing IDE output can be locked on Windows. Keep this launcher's output separate.
    $buildElement = '<build><directory>${project.basedir}/.local-builds/' + $BuildName + '</directory>'
    $pom = (Get-Content -LiteralPath (Join-Path $projectRoot 'pom.xml') -Raw).Replace('<build>', $buildElement)
    [IO.File]::WriteAllText($launchPom, $pom)
    $mavenOptions = @()
    if ($Offline) { $mavenOptions += '-o' }
    if ($SkipCompile) {
        if (-not (Test-Path -LiteralPath (Join-Path $projectRoot ".local-builds/$BuildName/classes/com/researchassistant/ResearchAssistantApiApplication.class"))) { throw 'Compile the selected build directory before using -SkipCompile.' }
        $mavenOptions += '-Dmaven.main.skip=true'
    }
    Write-Host "Starting backend on port $Port; OpenAI key present (value hidden)."
    & "$projectRoot/mvnw.cmd" @mavenOptions -f $launchPom "-Dmaven.repo.local=$env:USERPROFILE/.m2/repository" '-Dmaven.compiler.fork=true' '-Dmaven.test.skip=true' spring-boot:run '-Dspring-boot.run.jvmArguments=-Dspring.devtools.restart.enabled=false' "-Dspring-boot.run.arguments=--server.port=$Port"
    if ($LASTEXITCODE -ne 0) { throw "Backend exited with code $LASTEXITCODE" }
} finally {
    foreach ($name in $previous.Keys) { [Environment]::SetEnvironmentVariable($name, $previous[$name], 'Process') }
    if (Test-Path -LiteralPath $launchPom) { Remove-Item -LiteralPath $launchPom }
}
