# Descarga el catálogo de cartas Pokémon (inglés) del repositorio abierto PokemonTCG/pokemon-tcg-data.
# Uso (desde la raíz del proyecto):  powershell -File db/pokemon/descargar.ps1
$ErrorActionPreference = 'Stop'
$base = 'https://raw.githubusercontent.com/PokemonTCG/pokemon-tcg-data/master'
$dest = Join-Path $PSScriptRoot 'data'
New-Item -ItemType Directory -Force -Path (Join-Path $dest 'cards') | Out-Null

function Get-Archivo($url, $out) {
    for ($i = 1; $i -le 4; $i++) {
        try { Invoke-WebRequest -Uri $url -OutFile $out -UseBasicParsing; return }
        catch { Write-Host "reintento $i de $url ($($_.Exception.Message))"; Start-Sleep -Seconds 2 }
    }
    throw "No se pudo descargar $url"
}

Get-Archivo "$base/sets/en.json" (Join-Path $dest 'sets.json')
$sets = Get-Content (Join-Path $dest 'sets.json') -Raw -Encoding UTF8 | ConvertFrom-Json
$n = 0
foreach ($s in $sets) {
    $n++
    Write-Host "[$n/$($sets.Count)] $($s.id) $($s.name)"
    Get-Archivo "$base/cards/en/$($s.id).json" (Join-Path $dest "cards/$($s.id).json")
}
Write-Host "DESCARGA COMPLETA: $n sets"
