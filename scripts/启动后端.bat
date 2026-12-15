@echo off
chcp 65001 >nul
title 云镜推演 - 后端 (8080)
cd /d "%~dp0..\backend"

if not exist "target\cloudmirror.jar" (
  echo [错误] 还没构建出 target\cloudmirror.jar
  echo 请先在 IDEA 里运行 CloudMirrorApplication，或执行：
  echo    mvn -DskipTests package
  pause
  exit /b 1
)

REM 数据库口令不再写死在代码/编排里：优先用 MYSQL_PASSWORD 环境变量，其次读 application-local.yml
if not exist "src\main\resources\application-local.yml" (
  echo [提示] 没找到 application-local.yml，将尝试用 MYSQL_PASSWORD 环境变量连接 MySQL
  echo        如未设置该变量，可复制模板：
  echo          copy src\main\resources\application-local.yml.example src\main\resources\application-local.yml
)

echo 启动后端 http://127.0.0.1:8080  （MySQL + local 配置）
echo 健康检查 http://127.0.0.1:8080/api/health
java -jar target\cloudmirror.jar --spring.profiles.active=local
pause