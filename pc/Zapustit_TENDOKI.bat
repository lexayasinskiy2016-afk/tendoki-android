@echo off
cd /d "%~dp0"
title TENDOKI - ne zakryvay eto okno
echo.
echo   TENDOKI zapuskaetsya... Ne zakryvay eto okno, poka polzueshsya TENDOKI.
echo.
powershell -NoProfile -ExecutionPolicy Bypass -Command ^
 "$d=(Get-Location).Path; function Newest { Get-ChildItem -Path $d -Filter 'TENDOKI_PC*' -File | Where-Object { $_.Name -like '*.htm*' } | Sort-Object LastWriteTime -Descending | Select-Object -First 1 };" ^
 "if(-not (Newest)){ Write-Host '  Ne nashel fayl TENDOKI_PC v etoy papke. Polozhi ego ryadom s etim .bat'; Read-Host; exit };" ^
 "$l=New-Object Net.HttpListener; $l.Prefixes.Add('http://localhost:8080/');" ^
 "try { $l.Start() } catch { Write-Host '  TENDOKI uzhe zapushchen v drugom okne. Zakroy VSE chernye okna TENDOKI i zapusti snova.'; Read-Host; exit };" ^
 "Write-Host '  Gotovo! TENDOKI otkryt v brauzere.'; Start-Process ('http://localhost:8080/TENDOKI_PC.html?t=' + [DateTime]::Now.Ticks);" ^
 "while($l.IsListening){ $c=$l.GetContext(); $p=Newest; Write-Host ('  Otdayu: ' + $p.Name); $b=[IO.File]::ReadAllBytes($p.FullName);" ^
 " $c.Response.ContentType='text/html; charset=utf-8'; $c.Response.Headers.Add('Cache-Control','no-store'); $c.Response.OutputStream.Write($b,0,$b.Length); $c.Response.Close() }"
pause
