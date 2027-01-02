# Versioning

The version comes from the configuration, never from a build script. The first value that is set wins:

| From | Version name | Version code |
| --- | --- | --- |
| CI variable | `APP_VERSION_NAME` | `APP_VERSION_CODE` |
| GitHub Actions | | `GITHUB_RUN_NUMBER` |
| Gradle property | `app.version.name` | `app.version.code` |
| Default in `gradle.properties` | `0.1.0-SNAPSHOT` | `1` |

GitHub Actions always sets its number, so `-Papp.version.code` has no effect there. A version of your own on this computer:

```powershell
.\gradlew.bat :androidApp:assembleDebug `
  -Papp.version.name=0.2.0-dev `
  -Papp.version.code=2
```

The code must rise with every release, because stores and devices refuse an older one; do not derive it from the number of commits or the
time. Another CI passes its own build number as `APP_VERSION_CODE`. The name follows SemVer, such as `1.4.0` or `1.4.0-rc.1`. The
release workflow takes it from the tag (`docs/release.md`).
