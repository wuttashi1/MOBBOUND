$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
New-Item .paper/cache -ItemType Directory -Force | Out-Null
function Get-VerifiedArchive($Url,$File,$Hash) {
    if (!(Test-Path $File)) { Invoke-WebRequest -Uri $Url -OutFile $File }
    if ((Get-FileHash $File).Hash -ne $Hash) { throw "Invalid SHA256 $File" }
}
Push-Location .paper
try {
    $id='ef3dbc68b013deafdbbee3bebf1ba351671ebcda94a8f136809b7532d5ba2fe1'
    Get-VerifiedArchive "https://fill-data.papermc.io/v1/objects/$id/paper-26.2-135.jar" paper.jar $id
    Get-VerifiedArchive 'https://piston-data.mojang.com/v1/objects/823e2250d24b3ddac457a60c92a6a941943fcd6a/server.jar' cache/mojang_26.2.jar cdacdfb25898de5e4b4b0e5ddcc2722f77067e46605709c2d886c000ebb63ec5
    & "$env:JAVA_HOME/bin/java" '-Dpaperclip.patchonly=true' -jar paper.jar
    if ($LASTEXITCODE) { throw 'Paperclip failed' }
} finally { Pop-Location }

