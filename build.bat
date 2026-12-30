@echo off
setlocal
cd /d "%~dp0"
title VibePvPManager Derleyici

if not exist pom.xml (
  echo HATA: pom.xml bulunamadi. Once zip dosyasini klasore cikar.
  goto end
)

set "VER="
for /f "tokens=2 delims=. " %%v in ('javac -version 2^>^&1') do set "VER=%%v"
set /a NUM=VER 2>nul
if %NUM% LSS 21 (
  echo HATA: JDK 21 veya ustu bulunamadi.
  echo Kurmak icin CMD'ye sunu yaz, sonra bu dosyayi tekrar ac:
  echo   winget install EclipseAdoptium.Temurin.21.JDK
  goto end
)
set "JAVA_HOME="
for /f "tokens=1,* delims==" %%a in ('javac -J-XshowSettings:properties -version 2^>^&1 ^| findstr /c:"java.home"') do set "JAVA_HOME=%%b"
for /f "tokens=*" %%x in ("%JAVA_HOME%") do set "JAVA_HOME=%%x"
echo Kullanilan JDK: "%JAVA_HOME%"

set "MVN=mvn"
where mvn >nul 2>&1
if not errorlevel 1 goto build

set "MVN=%~dp0.maven\apache-maven-3.9.9\bin\mvn.cmd"
if exist "%MVN%" goto build

echo Maven indiriliyor...
powershell -NoProfile -Command "$ErrorActionPreference='Stop'; [Net.ServicePointManager]::SecurityProtocol='Tls12'; Invoke-WebRequest 'https://archive.apache.org/dist/maven/maven-3/3.9.9/binaries/apache-maven-3.9.9-bin.zip' -OutFile 'maven.zip'; Expand-Archive 'maven.zip' '.maven' -Force; Remove-Item 'maven.zip'"
if errorlevel 1 (
  echo HATA: Maven indirilemedi. Internet baglantini kontrol et.
  goto end
)

:build
echo Derleniyor, ilk seferde birkac dakika surebilir...
call "%MVN%" -B clean package
if errorlevel 1 (
  echo.
  echo HATA: Derleme basarisiz. Yukaridaki ERROR satirlarini kopyala.
  goto end
)
echo.
echo TAMAM! Jar dosyasi: target\VibePvPManager-1.0.jar
explorer target

:end
echo.
pause
