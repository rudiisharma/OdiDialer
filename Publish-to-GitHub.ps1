$ErrorActionPreference = 'Stop'
$source = $PSScriptRoot
function Run-Git {
    & git @args
    if ($LASTEXITCODE -ne 0) { throw "Git command failed (exit $LASTEXITCODE). See the output above." }
}
try {
    Write-Host 'OdiDialer - publish or repair existing GitHub repository'
    if (-not (Get-Command git -ErrorAction SilentlyContinue)) { throw 'Install Git for Windows first: https://git-scm.com/download/win' }
    $manifest = Join-Path $source 'publish-files.txt'
    if (-not (Test-Path -LiteralPath $manifest -PathType Leaf)) { throw 'Extract the complete ZIP first.' }
    $files = @(Get-Content -LiteralPath $manifest | Where-Object { $_.Trim() -ne '' })
    if ($files -notcontains '.github/workflows/android.yml') { throw 'Workflow missing from manifest.' }
    foreach ($file in $files) {
        if ($file -notmatch '^[a-zA-Z0-9._/-]+$' -or $file.StartsWith('/') -or $file -match '(^|/)\.\.(/|$)') { throw 'Invalid manifest path.' }
        if (-not (Test-Path -LiteralPath (Join-Path $source $file) -PathType Leaf)) { throw "Missing project file: $file" }
    }
    $repo = (Read-Host 'Paste your EXISTING or new GitHub HTTPS repository URL (ending in .git)').Trim()
    if ($repo -notmatch '\Ahttps://github\.com/[A-Za-z0-9-]+/[A-Za-z0-9_.-]+\.git\z') { throw 'Use https://github.com/OWNER/REPOSITORY.git without credentials.' }
    Write-Host 'This copies the packaged project files into a fresh clone of the remote default branch.'
    Write-Host 'Matching project files will be replaced in the clone; unrelated files and existing history are kept.'
    Write-Host 'Use a private OdiDialer repository. Never add lead lists, passwords or signing keys.'
    if ((Read-Host "Confirm repository $repo (type Y)") -ne 'Y') { throw 'Cancelled.' }
    $parent = Split-Path -Parent $source
    $checkout = Join-Path $parent ('OdiDialer-GitHub-' + (Get-Date -Format 'yyyyMMdd-HHmmss') + '-' + [Guid]::NewGuid().ToString('N').Substring(0,6))
    Write-Host "Local checkout: $checkout"
    Run-Git clone -- $repo $checkout
    Set-Location -LiteralPath $checkout
    $heads = @(Run-Git ls-remote --heads origin)
    if ($heads.Count -eq 0) {
        Run-Git symbolic-ref HEAD refs/heads/main
    } else {
        $localHeads = @(Run-Git for-each-ref --format='%(refname)' refs/heads)
        if ($localHeads.Count -eq 0) { throw 'Remote is not empty but default branch could not be checked out. Fix the default branch on GitHub and retry.' }
    }
    $branch = (Run-Git symbolic-ref --short HEAD).Trim()
    foreach ($file in $files) {
        $dest = Join-Path $checkout $file
        $dir = Split-Path -Parent $dest
        New-Item -ItemType Directory -Path $dir -Force | Out-Null
        Copy-Item -LiteralPath (Join-Path $source $file) -Destination $dest -Force
    }
    # Explicit paths include the leading-dot workflow folder even on Windows.
    Run-Git add -- @files
    Run-Git ls-files --error-unmatch -- .github/workflows/android.yml
    Run-Git status --short
    Run-Git diff --cached --stat
    if ((Read-Host "Publish these changes to $branch (type Y)") -ne 'Y') { throw 'Cancelled; clone retained for inspection.' }
    & git diff --cached --quiet
    $diffResult = $LASTEXITCODE
    if ($diffResult -eq 1) { Run-Git commit -m 'Prepare OdiDialer automatic APK workflow' }
    elseif ($diffResult -ne 0) { throw 'Could not inspect staged changes.' }
    Run-Git cat-file -e 'HEAD:.github/workflows/android.yml'
    Run-Git push -u origin $branch
    $localCommit = (Run-Git rev-parse HEAD).Trim()
    $remoteLine = @(Run-Git ls-remote origin "refs/heads/$branch")
    if ($remoteLine.Count -ne 1 -or ($remoteLine[0] -split '\s+')[0] -ne $localCommit) { throw 'Remote commit verification failed. Inspect the branch on GitHub.' }
    Write-Host 'SUCCESS: GitHub branch matches local commit containing the workflow.' -ForegroundColor Green
    Write-Host ('Workflow: ' + $repo.Substring(0,$repo.Length-4) + '/blob/' + $branch + '/.github/workflows/android.yml')
    Write-Host ('Actions: ' + $repo.Substring(0,$repo.Length-4) + '/actions')
    Write-Host "Keep this checkout for future commits and release tags: $checkout"
    exit 0
} catch {
    Write-Host $_.Exception.Message -ForegroundColor Red
    if ($checkout) { Write-Host "Local checkout (if created): $checkout" }
    Write-Host 'No force push or repository deletion was attempted.'
    exit 1
}
