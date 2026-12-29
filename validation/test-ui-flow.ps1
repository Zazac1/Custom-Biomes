# Development client or a local candidate JAR. All fixtures and outputs are confined to a fresh profile.
param(
    [ValidateSet('fr_fr','en_us','en_gb','es_es')][string]$Language = 'fr_fr',
    [ValidateSet('library','editor','transfer','guide','registry','full','preview','climate')][string]$Scenario = 'library',
    [switch]$WithModMenu,
    [switch]$WithDimensions,
    [ValidatePattern('^[0-9.]+-ui\.[0-9]+\+26\.3$')][string]$Candidate
)
$ErrorActionPreference = 'Stop'
Push-Location -LiteralPath (Split-Path -Parent $PSScriptRoot)
try {
    $id = "$Scenario-$Language-" + [guid]::NewGuid().ToString('N').Substring(0,8)
    $profile = "run-smoke-core-$id"
    $log = "validation/results/ui-$id.log"
    New-Item -ItemType Directory -Force -Path 'validation/results' | Out-Null
    New-Item -ItemType Directory -Path "$profile/saves" | Out-Null
    $flags = @('-PsmokeValidation',"-PsmokeClientRunDir=$profile")
    if ($Candidate) {
        $jar = "build/ui-candidate/custombiomes-$Candidate.jar"
        New-Item -ItemType Directory -Path "$profile/mods" | Out-Null
        Copy-Item -LiteralPath $jar -Destination "$profile/mods"
        $flags += @('-I','validation/test-ui-jar.gradle')
    }
    if ($WithDimensions) {
        if ($Scenario -ne 'full') { throw 'The combined regression requires full' }
        $flags += '-PboundedUiValidation'
        $partner = 'run-smoke-ui-home-en_us-acb2b964/mods/customdimensions-0.1.0-beta.3+26.3.jar'
        if ((Get-FileHash -LiteralPath $partner).Hash -ne 'DAF519A8A5EDBA0FB5739248BBB91FBD0A9B6169771302F4F86FB9B888D4A641') {
            throw 'Unexpected partner artifact'
        }
        New-Item -ItemType Directory -Force -Path "$profile/mods" | Out-Null
        Copy-Item -LiteralPath $partner -Destination "$profile/mods"
    }
    if ($Scenario -eq 'preview') {
        $flags += '-PpreviewValidation'
    }
    if ($Scenario -eq 'climate') { $flags += @('-PclimateValidation','-PboundedUiValidation') }
    if ($WithModMenu) { $flags += '-PwithModMenu' }
    if ($Scenario -in 'library','editor','full') { $flags += '-PbiomeEditorValidation' }
    if ($Scenario -in 'editor','registry','full') {
        $flags += '-PworldgenValidation'
        Copy-Item -LiteralPath 'run-smoke-partner/saves/cb-ui-playable' -Destination "$profile/saves/cb-ui-playable" -Recurse
    }
    if ($Scenario -in 'transfer','full') { $flags += '-PbetaExportValidation' }
    if ($Scenario -in 'guide','full') { $flags += '-PguideValidation' }
    Set-Content -LiteralPath "$profile/options.txt" -Value @("lang:$Language",'onboardAccessibility:false',
        'pauseOnLostFocus:false','renderDistance:2','simulationDistance:5') -Encoding ascii
    Write-Output "Profile $profile, log $log"
    & .\gradlew.bat verifyBiomeCore verifyTutorialTools verifyMenuLayout runSmokeClient @flags --offline --no-parallel --max-workers=1 --console=plain *> $log
    $code = $LASTEXITCODE
    Add-Content -LiteralPath $log -Value "gradle exit $code"
    if ($code -ne 0) { throw "Gradle failed, see $log" }
    if ($Candidate) {
        if (-not (Select-String -LiteralPath "$profile/logs/latest.log" -SimpleMatch "- custombiomes $Candidate" -Quiet)) {
            throw 'Fabric did not report the candidate version'
        }
        if ((Get-FileHash -LiteralPath $jar).Hash -ne (Get-FileHash -LiteralPath "$profile/mods/custombiomes-$Candidate.jar").Hash) {
            throw 'Candidate copy mismatch'
        }
    }
    $result = Get-Content -LiteralPath "$profile/smoke-result.json" -Raw | ConvertFrom-Json
    if ($result.status -ne 'PASS') { throw $result.error }
    $checks = @{library='library-07-compact';editor='biome-08b-export-created';registry='registry-04-tooltip';transfer='transfer-07-invalid';guide='guide-end'}
    foreach ($key in $checks.Keys) {
        if ($Scenario -in $key,'full' -and $result.checks -notcontains $checks[$key]) { throw "Missing $key" }
    }
    if ($Scenario -eq 'preview' -and $result.checks -notcontains 'preview-persistence') { throw 'Missing playable preview' }
    if ($Scenario -eq 'climate') {
        if ($result.checks -notcontains 'climate-persistence') { throw 'Climate checks missing' }
        python -X utf8 validation/verify-climate.py $id
        if ($LASTEXITCODE -ne 0) { throw 'Climate persistence mismatch' }
        Copy-Item -LiteralPath "$profile/climate.json" -Destination "validation/results/$id-proof.json"
    }
    if ($WithDimensions -and $result.checks -notcontains 'dimensions-global-return') { throw 'Missing Dimensions roundtrip' }
    if ($WithModMenu -and $result.checks -notcontains 'optional-modmenu-entrypoint') {
        throw 'Missing Mod Menu factory check'
    }
    if ($Scenario -eq 'preview') {
        python -X utf8 validation/verify-preview.py $id
        if ($LASTEXITCODE -ne 0) { throw 'Preview persistence mismatch' }
    }
    Write-Output "PASS $($result.checks.Count) checks"
} finally { Pop-Location }
