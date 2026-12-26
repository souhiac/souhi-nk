[CmdletBinding(DefaultParameterSetName = 'Jars')]
param(
    [Parameter(Mandatory)][ValidateSet('mot', 'lumi', 'nk')][string]$Platform,
    [Parameter(Mandatory, ParameterSetName = 'Jars')][string]$ServerJar,
    [Parameter(Mandatory, ParameterSetName = 'Jars')][string]$TransportJar,
    [Parameter(ParameterSetName = 'Jars')][string]$ServerClassPath = '',
    [Parameter(Mandatory, ParameterSetName = 'Gradle')][string]$TransportInputs
)

$ErrorActionPreference = 'Stop'
$Platform = $Platform.ToLowerInvariant()
$separator = [IO.Path]::PathSeparator
if ($PSCmdlet.ParameterSetName -eq 'Gradle') {
    $dependencies = @(Get-Content -LiteralPath $TransportInputs -Encoding UTF8)
    if ($dependencies.Count -lt 2) { throw 'Expected a Transport JAR and its runtime classpath.' }
    foreach ($dependency in $dependencies) {
        if (-not (Test-Path -LiteralPath $dependency -PathType Leaf)) {
            throw "Missing Transport build input: $dependency"
        }
    }
} else {
    $dependencies = @((Resolve-Path -LiteralPath $ServerJar).Path, (Resolve-Path -LiteralPath $TransportJar).Path)
    if ($ServerClassPath) {
        $dependencies += $ServerClassPath
    }
}
$classpath = $dependencies -join $separator
$build = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot 'build'))
$staging = Join-Path $build ([Guid]::NewGuid().ToString('N'))
$classes = Join-Path $staging 'classes'
$tests = Join-Path $staging 'tests'
$filename = if ($Platform -eq 'nk') { 'souhi-nk.jar' } else { "souhi-nk-$Platform.jar" }
$jar = Join-Path $build $filename
$null = New-Item -ItemType Directory -Force -Path $classes, $tests
try {
    $trees = @('main', $Platform)
    if ($Platform -ne 'nk') {
        $trees += 'multiversion'
    }
    $source = foreach ($tree in $trees) {
        Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot "src/$tree/java") -Recurse -Filter '*.java'
    }
    $testSource = Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot 'src/test/java') -Recurse -Filter '*.java'
    & javac --release 21 -encoding UTF-8 -proc:none -classpath $classpath -d $classes $source.FullName
    if ($LASTEXITCODE) { throw 'Companion compilation failed.' }
    & javac --release 21 -encoding UTF-8 -proc:none -classpath "$classes$separator$classpath" -d $tests $testSource.FullName
    if ($LASTEXITCODE) { throw 'Test compilation failed.' }
    & java -classpath "$tests$separator$classes$separator$classpath" dev.souhi.nk.PacketTest
    if ($LASTEXITCODE) { throw 'Souhi packet fixtures failed.' }

    $common = Get-Content -Raw -LiteralPath (Join-Path $PSScriptRoot 'src/main/resources/plugin.yml')
    $metadata = Get-Content -Raw -LiteralPath (Join-Path $PSScriptRoot "src/$Platform/resources/platform.yml")
    [IO.File]::WriteAllText((Join-Path $classes 'plugin.yml'), $metadata.TrimEnd() + [Environment]::NewLine + $common)
    & jar --create --file (Join-Path $staging 'plugin.jar') -C $classes .
    if ($LASTEXITCODE) { throw 'JAR packaging failed.' }
    Move-Item -LiteralPath (Join-Path $staging 'plugin.jar') -Destination $jar -Force
    Write-Output "Souhi packet fixtures passed. Built $jar"
} finally {
    $actual = (Resolve-Path -LiteralPath $staging).Path
    if ([IO.Path]::GetDirectoryName($actual) -eq $build -and [IO.Path]::GetFileName($actual) -match '^[a-f0-9]{32}$') {
        Remove-Item -LiteralPath $actual -Recurse -Force
    }
}
