import com.android.build.api.artifact.SingleArtifact

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// 발행하지 않는 확인용 앱. 소비 앱과 같은 조건(R8 전체 모드 + 리소스 축소, 앱 규칙은 기본 파일뿐)으로 release 를 만들어
// review·update·update-compose 의 consumer-rules.pro 만으로 SDK 구현과 Play 라이브러리가 남는지 본다(기기 없이 dex 만 읽는다).
// 실기기에서는 버튼마다 공개 메서드를 불러 본다 — Play 설치본이 아니면 인앱 업데이트·리뷰는 실패 결과로 돌아오는 것이 정상이다
android {
    namespace = "net.plumt.growth.sample"
    compileSdk = 36

    defaultConfig {
        applicationId = "net.plumt.growth.sample"
        // 라이브러리 모듈과 같은 최소값
        minSdk = 23
        targetSdk = 36
        versionCode = 1
        versionName = "1"
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            // 확인용이라 debug 키로 서명한다(CI 는 AGP 가 debug 키를 만든다)
            signingConfig = signingConfigs.getByName("debug")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    buildFeatures {
        compose = true
    }

    lint {
        abortOnError = true
        checkDependencies = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
    }
}

dependencies {
    implementation(project(":review"))
    // update-compose 가 update 를 api 로 물고 있어 앱은 한 줄만 넣는다
    implementation(project(":update-compose"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.activity.compose)
}

/**
 * R8 이 만든 mapping.txt 를 읽어, SDK 구현 클래스와 Play 라이브러리 코드가 release 에 남았는지 확인한다.
 * 구현 클래스는 공개 팩토리(`create`)에서만 이름 없이 닿으므로, 소비 앱이 규칙 없이도 남는지가 consumer-rules.pro 의 시험이다.
 * R8 은 클래스를 합치거나 인라인할 수 있어 클래스 줄이 `R8$$REMOVED$$CLASS` 가 아니거나, 합쳐진 코드가 메서드 줄에 이름을 남기면 "남았다" 로 본다.
 * 지워진 클래스가 있으면 어느 것인지 알려 주며 빌드를 실패시킨다(누락 클래스 같은 R8 오류는 release 빌드 자체가 실패한다).
 */
abstract class VerifyR8Kept : DefaultTask() {
    @get:InputFile
    abstract val mapping: RegularFileProperty

    /** 남아 있어야 하는 클래스 이름(점 표기) */
    @get:Input
    abstract val requiredClasses: ListProperty<String>

    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun verify() {
        val lines = mapping.get().asFile.readLines()
        val lines2 = requiredClasses.get().map { name ->
            val classLine = Regex("^" + Regex.escape(name) + "(\\$\\S*)? -> (\\S+):$")
            val kept = lines.any { line ->
                val m = classLine.find(line)
                if (m != null) !m.groupValues[2].startsWith("R8\$\$REMOVED") else line.startsWith(" ") && line.contains("$name.")
            }
            "$name: ${if (kept) "OK" else "지워짐"}"
        }
        report.get().asFile.writeText(lines2.joinToString("\n") + "\n")
        val problems = lines2.filterNot { it.endsWith(": OK") }
        check(problems.isEmpty()) {
            "R8 이 SDK 구현·Play 라이브러리 코드를 지웠다(review·update·update-compose 의 consumer-rules.pro 확인):\n" + problems.joinToString("\n")
        }
    }
}

androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        val verify = tasks.register<VerifyR8Kept>("verifyReleaseKept") {
            mapping.set(variant.artifacts.get(SingleArtifact.OBFUSCATION_MAPPING_FILE))
            requiredClasses.set(
                listOf(
                    // 구현 클래스 — 공개 인터페이스의 팩토리에서만 만들어진다
                    "net.plumt.growth.review.internal.DefaultReviewPrompt",
                    "net.plumt.growth.review.internal.DefaultReviewPolicy",
                    "net.plumt.growth.review.internal.PlayReviewLauncher",
                    "net.plumt.growth.review.internal.SharedPreferencesReviewStore",
                    "net.plumt.growth.update.internal.DefaultAppUpdater",
                    "net.plumt.growth.update.internal.DefaultForceUpdateChecker",
                    "net.plumt.growth.update.internal.DefaultPlayUpdateClient",
                    "net.plumt.growth.update.internal.DefaultPlayUpdateStrategy",
                    // Compose 어댑터
                    "net.plumt.growth.update.compose.AppUpdateState",
                    // Play 라이브러리 — SDK 가 부르는 쪽이 살아 있어야 한다
                    "com.google.android.play.core.review.ReviewInfo",
                    "com.google.android.play.core.appupdate.AppUpdateInfo",
                ),
            )
            report.set(layout.buildDirectory.file("reports/r8-kept/release.txt"))
        }
        tasks.named("check") { dependsOn(verify) }
    }
}
