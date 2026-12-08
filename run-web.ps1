# 도서관 시스템 서버를 켭니다. 끄려면 Ctrl+C.
# 이용자 사이트: http://localhost:8080/   직원 사이트: http://localhost:8080/staff/
$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [Text.Encoding]::UTF8
$env:MAVEN_OPTS = '-Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8'
Set-Location (Join-Path $PSScriptRoot 'backend')
& .\mvnw.cmd -q compile exec:java "-Dexec.mainClass=library.web.WebServer"
