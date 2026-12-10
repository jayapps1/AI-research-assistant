$ErrorActionPreference = 'Stop'
# Verify existing configuration without writing credentials or provider error bodies.
$projectRoot = Split-Path -Parent $PSScriptRoot
$key = $env:OPENAI_API_KEY
if ([string]::IsNullOrWhiteSpace($key)) {
    [xml]$ide = Get-Content -LiteralPath (Join-Path $projectRoot '.idea/workspace.xml') -Raw
    $configuration = @($ide.SelectNodes('//configuration')) | Where-Object {
        $_.name -eq 'ResearchAssistantApiApplication' -or
        $_.SelectSingleNode('option[@name="MAIN_CLASS_NAME"][@value="com.researchassistant.ResearchAssistantApiApplication"]')
    } | Select-Object -First 1
    if ($configuration) { $key = $configuration.SelectSingleNode('envs/env[@name="OPENAI_API_KEY"]').value }
}
if ([string]::IsNullOrWhiteSpace($key)) { throw 'Existing OpenAI key unavailable; run the backend from IntelliJ.' }
$model = if ($env:AI_IMAGE_MODEL) { $env:AI_IMAGE_MODEL } else { 'gpt-image-2.6-sunburst' }
$body = @{
    model=$model; n=1; size='1536x1024'; quality='high'; output_format='png'
    prompt='Create a realistic editorial illustration of a modern academic research workspace: a desk with organized intake folders, a review notebook and an approval tray, natural window lighting, physically plausible materials, clear composition, restrained colors, professional publication quality. Include the small visible label AI-generated illustration. This is illustrative artwork, not research evidence.'
} | ConvertTo-Json
try {
    $response = Invoke-WebRequest -UseBasicParsing -Uri 'https://api.openai.com/v1/images/generations' -Method Post -Headers @{Authorization="Bearer $key"} -ContentType 'application/json' -Body $body -TimeoutSec 200
    $result = $response.Content | ConvertFrom-Json
    $bytes = [Convert]::FromBase64String($result.data[0].b64_json)
    $directory = Join-Path $projectRoot 'target/multimodal-acceptance'
    [IO.Directory]::CreateDirectory($directory) | Out-Null
    [IO.File]::WriteAllBytes((Join-Path $directory 'live-provider-image.png'), $bytes)
    @{model=$model;bytes=$bytes.Length;requestId=$response.Headers['x-request-id'];usage=$result.usage} | ConvertTo-Json -Depth 5
} catch {
    $status = if ($_.Exception.Response) { [int]$_.Exception.Response.StatusCode } else { 'transport failure' }
    throw "Live OpenAI image verification failed: $status. Provider body and credentials withheld."
} finally { $key = $null }
