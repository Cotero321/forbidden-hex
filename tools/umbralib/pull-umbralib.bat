@echo off
chcp 65001 >nul
rem 拉取 UmbralLib 远端 master 的最新内容到 libs/UmbralLib（git 子模块），并重新构建库 jar。
rem 本体从 libs/UmbralLib/build/libs 读取库 jar，所以拉取或在 libs 里改库后都要构建一次。
rem 拉取后本体会显示 libs/UmbralLib 有改动：这是记录的库版本变了，需要固定这个版本时再提交。
cd /d "%~dp0..\.."
git submodule update --init --remote --merge libs/UmbralLib
if errorlevel 1 (
  echo.
  echo 拉取失败：请检查网络，或 libs/UmbralLib 里是否有未提交的改动。
  goto done
)
echo.
echo 当前 UmbralLib 最近提交：
git -C libs/UmbralLib log --oneline -5
echo.
echo 构建 UmbralLib ...
pushd libs\UmbralLib
call gradlew.bat build -Pnet.minecraftforge.gradle.check.certs=false
if errorlevel 1 (echo 构建失败，见上方输出。) else (dir /b build\libs)
popd
:done
echo.
pause
