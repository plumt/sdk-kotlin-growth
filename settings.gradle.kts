pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "sdk-kotlin-growth"

include(":review")
include(":update")
include(":update-compose")
// 발행하지 않는다 — 소비 앱과 같은 조건(R8 전체 모드 + 리소스 축소)으로 release 를 만들어 consumer-rules.pro 만으로 충분한지 빌드마다 확인한다
include(":sample")
