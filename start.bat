@echo off
chcp 65001 >nul
setlocal
cd /d "%~dp0"

if exist ".env" (
  for /f "usebackq eol=# tokens=1,* delims==" %%A in (".env") do (
    if not "%%~A"=="" set "%%~A=%%~B"
  )
)

if not defined DB_PASSWORD (
  echo 未配置 DB_PASSWORD。请复制 .env.example 为 .env，并填写数据库口令。
  exit /b 1
)

set "JAR=CodeSentry.jar"
if not exist "%JAR%" set "JAR=code\codesentry-bootstrap\target\codesentry-server.jar"
if not exist "%JAR%" (
  echo 未找到可执行 JAR。请先按 README 构建前端与后端。
  exit /b 1
)

if defined JAVA_OPTS (
  java %JAVA_OPTS% -Dfile.encoding=UTF-8 -jar "%JAR%" %*
) else (
  java -Dfile.encoding=UTF-8 -jar "%JAR%" %*
)
set "EXITCODE=%ERRORLEVEL%"
if not "%EXITCODE%"=="0" pause
exit /b %EXITCODE%
