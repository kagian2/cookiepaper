@echo off
rem Starts CookiePaper. It needs Java 25 or newer.
setlocal
cd /d "%~dp0"

rem RAM = the Java heap. The whole process needs about 1 GB more: 4 GB free -> 3G, 3 GB free -> 2G.
rem 3G is the comfortable size: with 24 players 2G works, but pauses for about 0.7 s now and then.
if not defined RAM set "RAM=3G"
if not defined JAR set "JAR=cookiepaper.jar"
if not defined JAVA set "JAVA=java"

set "VERSION="
for /f "tokens=3" %%v in ('call "%JAVA%" -version 2^>^&1 ^| findstr /i "version"') do if not defined VERSION set "VERSION=%%~v"
if not defined VERSION (
  echo Java was not found. Install Java 25, or set JAVA to the full path of java.exe.
  pause & exit /b 1
)
for /f "delims=.-+" %%m in ("%VERSION%") do set "MAJOR=%%m"
if %MAJOR% LSS 25 (
  echo CookiePaper needs Java 25, this is Java %VERSION%.
  pause & exit /b 1
)
if not exist "%JAR%" (
  echo %JAR% is not in %CD%.
  pause & exit /b 1
)

rem The first run of a new server only writes config\leaf-loader.yml and would stop there. Let it do that and
rem unpack its files now, without starting a server, so the real start below runs once and a crash is never retried.
if exist "config\leaf-loader.yml" goto run
echo First start: preparing the server files.
"%JAVA%" -Dpaperclip.patchonly=true -jar "%JAR%"
if errorlevel 1 (
  echo Preparing the server files failed, see above.
  pause & exit /b 1
)

:run
rem Compact object headers (needs Java 25): smaller objects, about 9%% less live heap, no cost seen in mspt.
rem G1, the default collector, is right for 2-4 GB: ZGC needs much more memory and stalled at 3 GB.
rem With 8 GB or more free, try: set "FLAGS=-XX:+UseCompactObjectHeaders -XX:+UseZGC" and set "RAM=4G" for near-zero pauses.
rem Do not set -Xms as high as RAM and do not add AlwaysPreTouch: the server would take all of it at once.
if not defined FLAGS set "FLAGS=-XX:+UseCompactObjectHeaders"

"%JAVA%" -Xms1G -Xmx%RAM% %FLAGS% -jar "%JAR%" --nogui
pause
