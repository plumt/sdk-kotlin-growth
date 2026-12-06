package net.plumt.growth.update

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 값을 하나 더할 때 고치는 곳은 정의 한 곳이다. 그 정의에서 파생되는 문서(ERRORS.md·README·CHANGELOG)가 어긋나면 여기서 실패한다.
 * 세 모듈(review·update·update-compose)의 버전·설치 줄·CHANGELOG 도 여기서 함께 본다. 값 목록은 공개 API 덤프(`.api`)에서 읽는다.
 */
class DocsConsistencyTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile }
    private val errors = File(root, "ERRORS.md").readText()
    private val readme = File(root, "README.md").readText()
    private val changelog = File(root, "CHANGELOG.md").readText()

    private val modules = listOf("review", "update", "update-compose")

    private fun version(module: String): String = File(root, "$module/gradle.properties").readLines()
        .first { it.startsWith("VERSION_NAME=") }.substringAfter('=')

    private val apiLines: List<String> = modules.flatMap { File(root, "$it/api/$it.api").readLines() }

    /** `.api` 에서 [owner] 안에 중첩된 공개 하위 타입의 단순 이름(`Companion`·`Builder` 는 제외). */
    private fun nested(owner: String): List<String> = apiLines
        .filter { it.startsWith("public ") && it.endsWith("{") && it.contains(" class $owner\$") }
        .map { it.substringAfter(" class $owner\$").substringBefore(" ") }
        .filter { it != "Companion" && it != "Builder" && !it.contains('$') }
        .sorted()

    private val reviewPkg = "net/plumt/growth/review"
    private val updatePkg = "net/plumt/growth/update"

    @Test fun `README 설치 줄과 모듈 표의 버전이 빌드 버전과 같다`() {
        for (module in modules) {
            val line = "net.plumt.growth:$module:${version(module)}"
            assertTrue("README 에 설치 줄이 없다: $line", readme.contains(line))
            val row = readme.lines().firstOrNull { it.startsWith("| `$module` |") }
            assertTrue("README 모듈 표에 $module 행이 없다", row != null)
            assertTrue("README 모듈 표의 $module 버전이 ${version(module)} 가 아니다: $row", row!!.trimEnd().endsWith("| ${version(module)} |"))
        }
    }

    @Test fun `README 의 설치 줄에 옛 버전이 남지 않는다`() {
        val stale = Regex("""net\.plumt\.growth:[A-Za-z0-9-]+:([0-9]+\.[0-9]+\.[0-9]+)""").findAll(readme)
            .filter { m -> modules.none { module -> m.value.contains(":$module:") && m.groupValues[1] == version(module) } }
            .map { it.value }.toList()
        assertTrue("README 의 설치 줄이 빌드 버전과 다르다: $stale", stale.isEmpty())
    }

    @Test fun `CHANGELOG 는 세 모듈의 Unreleased 와 현재 버전을 적고 Unreleased 는 비어 있다`() {
        for (module in modules) {
            assertTrue("CHANGELOG 에 $module 절이 없다", changelog.contains("\n## $module\n"))
            val section = changelog.substringAfter("\n## $module\n").substringBefore("\n## ")
            assertTrue("CHANGELOG 의 $module 은 [Unreleased] 로 시작해야 한다", section.trimStart().startsWith("### [Unreleased]"))
            val unreleased = section.substringAfter("### [Unreleased]").substringBefore("### [")
            assertTrue("CHANGELOG 의 $module [Unreleased] 가 비어 있지 않다: $unreleased", unreleased.isBlank())
            val current = section.substringAfter("### [${version(module)}]", "").substringBefore("\n### [")
            assertTrue("CHANGELOG 의 $module 에 ${version(module)} 이 없다", current.isNotBlank())
        }
    }

    @Test fun `0점1점0 의 CHANGELOG 는 깨짐 표로 옮기는 법을 적는다`() {
        for (module in modules) {
            val section = changelog.substringAfter("\n## $module\n").substringBefore("\n## ")
            val current = section.substringAfter("### [0.1.0]").substringBefore("\n### [")
            assertTrue("CHANGELOG 의 $module 0.1.0 에 #### 깨짐 이 없다", current.contains("#### 깨짐"))
            assertTrue("CHANGELOG 의 $module 0.1.0 깨짐 표 머리글이 없다", current.contains("| 0.0.1 | 0.1.0 | 옮기는 법 |"))
        }
    }

    @Test fun `세 모듈의 버전 형식이 같다`() {
        for (module in modules) assertTrue("$module 버전 형식: ${version(module)}", Regex("""[0-9]+\.[0-9]+\.[0-9]+""").matches(version(module)))
    }

    @Test fun `ERRORS 는 모든 실패 분류와 결과 하위 타입과 예외 타입을 적는다`() {
        val names = listOf(
            "$reviewPkg/ReviewDenyReason", "$updatePkg/CheckFailureReason",
        ).flatMap { owner -> nested(owner).map { "`$it`" } }
        val missingNames = names.filterNot { errors.contains(it) }
        assertTrue("ERRORS.md 에 없는 분류: $missingNames", missingNames.isEmpty())
        val results = listOf("review/ReviewOutcome", "review/ReviewEvaluation", "review/ReviewRecordResult", "update/StoreOpenResult")
            .flatMap { owner -> nested("net/plumt/growth/$owner").map { "${owner.substringAfter('/')}.$it" } }
        val missingResults = results.filterNot { errors.contains(it) }
        assertTrue("ERRORS.md 에 없는 결과 타입: $missingResults", missingResults.isEmpty())
        assertTrue("검사 대상이 비었다", names.size >= 14 && results.size >= 11)
        val types = listOf("IllegalArgumentException", "ReviewPromptException", "UpdateException", "CancellationException")
        val missingTypes = types.filterNot { errors.contains("`$it`") }
        assertTrue("ERRORS.md 에 없는 예외: $missingTypes", missingTypes.isEmpty())
    }

    @Test fun `ERRORS 의 분류 표 행 수가 분류 개수와 같다`() {
        for ((heading, owner) in listOf("### `ReviewDenyReason`" to "$reviewPkg/ReviewDenyReason", "### `CheckFailureReason`" to "$updatePkg/CheckFailureReason")) {
            val section = errors.substringAfter(heading).substringBefore("\n## ").substringBefore("\n### ")
            val rows = section.lines().count { Regex("""^\| `[A-Za-z]+` \|""").containsMatchIn(it) }
            assertEquals("ERRORS.md $heading 표의 행 수", nested(owner).size, rows)
        }
    }

    @Test fun `README 는 닫힌 집합의 모든 값과 가짜 구현을 적는다`() {
        val owners = listOf(
            "review/ReviewOutcome", "review/ReviewDenyReason", "review/ReviewRecordResult", "review/ReviewEvaluation",
            "update/ForceUpdateDecision", "update/CheckFailureReason", "update/StoreOpenResult", "update/compose/UpdateUiModel",
        )
        val missing = owners.flatMap { owner -> nested("net/plumt/growth/$owner").filterNot { readme.contains(it) }.map { "$owner.$it" } }
        assertTrue("README 에 없는 값: $missing", missing.isEmpty())
        val fakes = listOf("FakeReviewPrompt", "FakeReviewLauncher", "FakeAppUpdater", "FakeForceUpdateChecker", "FakePlayUpdateClient")
        val missingFakes = fakes.filterNot { readme.contains(it) }
        assertTrue("README 에 없는 가짜 구현: $missingFakes", missingFakes.isEmpty())
    }

    @Test fun `README 는 API 레벨 표와 알려진 한계를 둔다`() {
        assertTrue(readme.contains("## API 레벨별 동작"))
        assertTrue(readme.contains("## 알려진 한계"))
        assertTrue(readme.contains("| 23 "))
        assertTrue(readme.contains("| 28 "))
    }

    @Test fun `README 는 1점0 전 호환 정책을 밝히고 진입점 생성 방식을 팩토리로 적는다`() {
        assertTrue(readme.contains("1.0.0 전까지는 마이너 버전에서도 공개 API 가 바뀔 수 있다"))
        for (factory in listOf("ReviewPrompt.create(", "AppUpdater.create(", "ForceUpdateChecker.create(", "rememberAppUpdateState(")) {
            assertTrue("README 에 $factory 예시가 없다", readme.contains(factory))
        }
    }

    @Test fun `README 에 사라진 공개 심볼이 남지 않는다`() {
        val removed = listOf(
            "DefaultReviewPolicy", "InMemoryReviewStore", "SharedPreferencesReviewStore", "PlayReviewLauncher",
            "DefaultPlayUpdateStrategy", "UpdateActionResolver", "InstalledVersion.of", "SOURCE_UNAVAILABLE", "REQUEST_IN_PROGRESS",
        )
        assertTrue("README 에 사라진 심볼: ${removed.filter { readme.contains(it) }}", removed.none { readme.contains(it) })
    }

    @Test fun `minSdk 는 README 와 빌드 설정이 같다`() {
        for (module in modules) {
            val minSdk = File(root, "$module/build.gradle.kts").readText().let { Regex("""minSdk = ([0-9]+)""").find(it)!!.groupValues[1] }
            assertEquals("$module minSdk", "23", minSdk)
        }
        assertTrue(readme.contains("minSdk 23"))
    }

    @Test fun `공개 파일에 개인 경로가 없다`() {
        // 홈 디렉터리 접두를 문자열 하나로 적지 않는다 — 이 파일 자체가 개인 경로 검사에 걸리지 않게 나눠 만든다
        val home = listOf("", "Users", "").joinToString("/")
        for (name in listOf("README.md", "CHANGELOG.md", "ERRORS.md")) {
            assertTrue("$name 에 개인 경로가 있다", !File(root, name).readText().contains(home))
        }
    }
}
