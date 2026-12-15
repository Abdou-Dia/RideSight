# Crée sur le Bureau le raccourci « RideSight - validation du journal » : un double-clic ouvre
# PowerShell dans le dépôt, récupère le dernier relevé (git pull) et lance « python demarrer.py »,
# qui importe le journal et ouvre l'écran de validation dans le navigateur.
# La fenêtre reste ouverte : la fermer (ou Ctrl+C) arrête l'écran de validation.
#
# Usage, une fois (ou après avoir déplacé le dépôt) :
#   powershell -ExecutionPolicy Bypass -File scripts\creer_raccourci.ps1

$ErrorActionPreference = 'Stop'

$depot = Split-Path -Parent $PSScriptRoot
$icone = Join-Path $depot 'admin\icone.ico'
$nom = 'RideSight - validation du journal'
$bureau = [Environment]::GetFolderPath('Desktop')
$chemin = Join-Path $bureau "$nom.lnk"

if (-not (Get-Command python -ErrorAction SilentlyContinue)) {
    throw "python est introuvable dans le PATH : installe-le avant de créer le raccourci."
}

# Le « `$ » reste tel quel dans le raccourci : il est lu à chaque lancement.
$commande = "`$host.UI.RawUI.WindowTitle = '$nom'; " +
    "git pull --ff-only; python demarrer.py"

$shell = New-Object -ComObject WScript.Shell
$raccourci = $shell.CreateShortcut($chemin)
$raccourci.TargetPath = Join-Path $env:SystemRoot 'System32\WindowsPowerShell\v1.0\powershell.exe'
$raccourci.Arguments = "-NoExit -NoLogo -Command `"$commande`""
$raccourci.WorkingDirectory = $depot
$raccourci.IconLocation = "$icone,0"
$raccourci.Description = 'Importe le dernier relevé et ouvre la validation du journal RideSight'
$raccourci.Save()

Write-Host "Raccourci créé : $chemin"
