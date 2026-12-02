$ErrorActionPreference = "Stop"

if ($env:OS -ne "Windows_NT") {
    throw "This packaging script must be run on Windows."
}

$maven = Get-Command mvn -ErrorAction Stop
$jpackage = Get-Command jpackage -ErrorAction Stop
$projectRoot = Split-Path -Parent $PSScriptRoot
$targetDirectory = Join-Path $projectRoot "target"
$inputDirectory = Join-Path $targetDirectory "package-input"
$dependenciesDirectory = Join-Path $targetDirectory "dependency"
$outputDirectory = Join-Path $targetDirectory "dist"
$stagingDirectory = Join-Path $env:TEMP ("FileVault-jpackage-" + [Guid]::NewGuid().ToString("N"))
$pom = [xml](Get-Content -LiteralPath (Join-Path $projectRoot "pom.xml") -Raw)
$projectVersion = $pom.SelectSingleNode("/*[local-name()='project']/*[local-name()='version']").InnerText
$artifactId = $pom.SelectSingleNode("/*[local-name()='project']/*[local-name()='artifactId']").InnerText
$jarName = "$artifactId-$projectVersion.jar"
$jarPath = Join-Path $targetDirectory $jarName
$iconPath = Join-Path $projectRoot "src\main\resources\com\filevault\filevault.ico"

if (-not (Test-Path -LiteralPath $iconPath -PathType Leaf)) {
    throw "Windows app icon not found: $iconPath"
}

Push-Location $projectRoot
try {
    $mavenArguments = @(
        "clean",
        "package",
        "org.apache.maven.plugins:maven-dependency-plugin:3.8.1:copy-dependencies",
        "-DincludeScope=runtime"
    )
    & $maven.Source @mavenArguments
    if ($LASTEXITCODE -ne 0) {
        throw "Maven packaging failed with exit code $LASTEXITCODE."
    }

    if (-not (Test-Path -LiteralPath $jarPath -PathType Leaf)) {
        throw "Packaged application JAR not found: $jarPath"
    }
    if (-not (Test-Path -LiteralPath $dependenciesDirectory -PathType Container)) {
        throw "Maven did not create the runtime dependencies directory."
    }

    if (Test-Path -LiteralPath $inputDirectory) {
        Remove-Item -LiteralPath $inputDirectory -Recurse -Force
    }
    if (Test-Path -LiteralPath $outputDirectory) {
        Remove-Item -LiteralPath $outputDirectory -Recurse -Force
    }
    $libraryDirectory = Join-Path $inputDirectory "lib"
    New-Item -ItemType Directory -Path $libraryDirectory -Force | Out-Null
    Copy-Item -LiteralPath $jarPath -Destination $inputDirectory
    $dependencyJars = @(Get-ChildItem -LiteralPath $dependenciesDirectory -Filter "*.jar" -File)
    if ($dependencyJars.Count -eq 0) {
        throw "No runtime dependency JARs were copied by Maven."
    }
    Copy-Item -LiteralPath $dependencyJars.FullName -Destination $libraryDirectory

    $numericVersion = ($projectVersion -replace "-.*$", "")
    while (($numericVersion.Split(".")).Count -lt 3) {
        $numericVersion += ".0"
    }
    New-Item -ItemType Directory -Path $stagingDirectory -Force | Out-Null
    $stagedImageDirectory = Join-Path $stagingDirectory "FileVault"
    $jpackageArguments = @(
        "--type", "app-image",
        "--name", "FileVault",
        "--input", $inputDirectory,
        "--main-jar", $jarName,
        "--main-class", "com.filevault.Main",
        "--dest", $stagingDirectory,
        "--app-version", $numericVersion,
        "--vendor", "Achilix",
        "--description", "Local file and application storage manager",
        "--icon", $iconPath
    )
    & $jpackage.Source @jpackageArguments
    if ($LASTEXITCODE -ne 0) {
        throw "jpackage failed with exit code $LASTEXITCODE."
    }

    $stagedExecutablePath = Join-Path $stagedImageDirectory "FileVault.exe"
    if (-not (Test-Path -LiteralPath $stagedExecutablePath -PathType Leaf)) {
        throw "jpackage completed but the FileVault.exe launcher was not created."
    }

    New-Item -ItemType Directory -Path $outputDirectory -Force | Out-Null
    Copy-Item -LiteralPath $stagedImageDirectory -Destination $outputDirectory -Recurse
    $imageDirectory = Join-Path $outputDirectory "FileVault"
    $executablePath = Join-Path $imageDirectory "FileVault.exe"
    if (-not (Test-Path -LiteralPath $executablePath -PathType Leaf)) {
        throw "Could not copy the packaged launcher into the distribution directory."
    }

    $archivePath = Join-Path $outputDirectory "FileVault-portable-windows.zip"
    Compress-Archive -Path $imageDirectory -DestinationPath $archivePath -Force

    Write-Output "Portable app: $imageDirectory"
    Write-Output "Executable: $executablePath"
    Write-Output "Shareable archive: $archivePath"
} finally {
    if (Test-Path -LiteralPath $stagingDirectory) {
        Remove-Item -LiteralPath $stagingDirectory -Recurse -Force
    }
    Pop-Location
}
