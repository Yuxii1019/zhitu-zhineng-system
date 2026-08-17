@echo off
chcp 65001 >nul
cd /d "%~dp0\..\..\backend"
echo [职途智配] 正在启动 Spring Boot 后端...
mvn spring-boot:run
pause
