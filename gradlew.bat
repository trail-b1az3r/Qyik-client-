@rem
@rem Qyik Client - Gradle Wrapper Stub (Windows)
@rem
@rem This is a simplified wrapper script. For a full project setup, generate the
@rem real wrapper with:  gradle wrapper --gradle-version 8.10
@rem

@if "%DEBUG%"=="" @echo off
setlocal

set "APP_HOME=%~dp0"
set "GRADLE_VERSION=8.10"

set "GRADLE_DIST=%APP_HOME%gradle\wrapper\gradle-wrapper.jar"
set "GRADLE_PROPS=%APP_HOME%gradle\wrapper\gradle-wrapper.properties"

if exist "%GRADLE_DIST%" if exist "%GRADLE_PROPS%" (
    set "JAVA_CMD=java"
    if defined JAVA_HOME set "JAVA_CMD=%JAVA_HOME%\bin\java"

    "%JAVA_CMD%" %JAVA_OPTS% %GRADLE_OPTS% ^
        "-Dorg.gradle.appname=%~n0" ^
        -classpath "%GRADLE_DIST%" ^
        org.gradle.wrapper.GradleWrapperMain %*
    goto end
)

@rem Fall back to system-installed Gradle
where gradle >nul 2>nul
if %ERRORLEVEL% equ 0 (
    gradle %*
    goto end
)

echo ERROR: Gradle wrapper jar not found and 'gradle' is not on PATH. >&2
echo Run 'gradle wrapper --gradle-version %GRADLE_VERSION%' to generate the wrapper. >&2
exit /b 1

:end
endlocal
