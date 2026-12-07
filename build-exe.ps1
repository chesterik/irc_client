$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot

$jdk = $env:JAVA_HOME

if (-not $jdk) { throw 'JDK 25 not found. Set the JAVA_HOME variable.' }

Write-Host "JDK: $jdk"

$mvn = (Get-Command mvn.cmd -ErrorAction SilentlyContinue).Source
if (-not $mvn) {
    $mvn = Get-ChildItem 'C:\Program Files\JetBrains' -Recurse -Filter mvn.cmd -ErrorAction SilentlyContinue |
        Select-Object -First 1 -ExpandProperty FullName
}

if (-not $mvn) { throw 'Maven not found.' }

Write-Host 'Compiling...'
& $mvn -q compile

if ($LASTEXITCODE) { throw 'Compilation failed.' }

Write-Host 'Copying libraries'
Remove-Item target\libs, target\dist-in, target\dist -Recurse -Force -ErrorAction SilentlyContinue
& $mvn -q dependency:copy-dependencies -DoutputDirectory=target/libs -DincludeScope=runtime

if ($LASTEXITCODE) { throw 'Failed to copy dependencies.' }

New-Item -ItemType Directory target\dist-in | Out-Null
Get-ChildItem target\libs -Filter *.jar |
    Where-Object { $_.Name -notmatch '^javafx-' -or $_.Name -match '-win\.jar$' } |
    Copy-Item -Destination target\dist-in

Write-Host 'Packaging strim.jar'
& "$jdk\bin\jar.exe" --create --file target\dist-in\strim.jar -C target\classes .

if ($LASTEXITCODE) { throw 'Failed to create jar.' }

Write-Host 'Building portable Strim folder'
& "$jdk\bin\jpackage.exe" --type app-image --name Strim --module-path target\dist-in --module ircclient/ua.kpi.ircclient.app.IrcClientApp --dest target\dist

if ($LASTEXITCODE) { throw 'jpackage failed.' }

Write-Host 'Creating Strim.zip'
Compress-Archive -Path target\dist\Strim -DestinationPath target\dist\Strim.zip -Force

Write-Host "`nDone!"