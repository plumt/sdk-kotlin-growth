package net.plumt.growth.update

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 세 모듈(review·update·update-compose)의 공개 API 덤프(`.api`)가 SDK 규칙을 어기지 않는지 본다 — 공개 enum·`DefaultImpls`·data class 의
 * `copy`/`componentN`·구현 클래스 노출·서드파티(Play) 타입 노출·컴파일러 산물이 다시 생기면 여기서 실패한다.
 * 닫힌 집합은 sealed 인터페이스, 열린 확장점은 인터페이스다.
 */
class ApiRulesTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile }

    private val dumps: Map<String, List<String>> = listOf("review", "update", "update-compose")
        .associateWith { File(root, "$it/api/$it.api").readLines() }

    private val allLines: List<String> get() = dumps.values.flatten()

    private fun publicTypes(): List<String> = allLines.filter { it.startsWith("public ") && it.endsWith("{") }

    @Test fun `공개 enum 이 없다`() {
        val enums = publicTypes().filter { it.contains(": java/lang/Enum") }
        assertTrue("공개 enum: $enums", enums.isEmpty())
    }

    @Test fun `DefaultImpls 가 공개되지 않는다`() {
        val impls = publicTypes().filter { it.contains("\$DefaultImpls") }
        assertTrue("DefaultImpls 노출(jvm-default 확인): $impls", impls.isEmpty())
    }

    @Test fun `공개 data class 의 copy·componentN 이 없다`() {
        val members = allLines.filter { Regex("""public (final )?fun (copy|component[0-9]+) """).containsMatchIn(it) }
        assertTrue("copy·componentN: $members", members.isEmpty())
    }

    @Test fun `Compose 컴파일러 산물이 공개되지 않는다`() {
        val synthetic = publicTypes().filter { it.contains("ComposableSingletons") || it.contains("\$\$ExternalSyntheticLambda") }
        assertTrue("컴파일러 산물 노출: $synthetic", synthetic.isEmpty())
    }

    @Test fun `닫힌 결과 타입은 공개 인터페이스다`() {
        val abstracts = publicTypes().filter { it.startsWith("public abstract class") }
        assertTrue("abstract class: $abstracts", abstracts.isEmpty())
        val closed = listOf(
            "review/ReviewOutcome", "review/ReviewEvaluation", "review/ReviewRecordResult", "review/ReviewDecision",
            "review/ReviewDenyReason", "review/ReviewLaunchResult",
            "update/ForceUpdateDecision", "update/CheckFailureReason", "update/UpdateAction", "update/PlayUpdateType",
            "update/PlayUpdateAvailability", "update/PlayUpdateResult", "update/PlayInstallStatus", "update/StoreOpenResult",
            "update/compose/UpdateUiModel",
        )
        for (name in closed) {
            val line = publicTypes().firstOrNull { it.contains(" net/plumt/growth/$name ") || it.contains(" net/plumt/growth/$name:") }
            assertTrue("$name 이 공개 인터페이스가 아니다: $line", line != null && line.startsWith("public abstract interface class"))
        }
    }

    @Test fun `구현 클래스가 공개되지 않는다`() {
        val leaked = publicTypes().filter { Regex("""/(Default|Real)[A-Za-z0-9_]*[ :]|Impl[ :]""").containsMatchIn(it) }
        assertTrue("구현 클래스 노출: $leaked", leaked.isEmpty())
        val resolver = publicTypes().filter { it.contains("UpdateActionResolver") || it.contains("PlayReviewLauncher") || it.contains("InMemoryReviewStore") }
        assertTrue("내부 알고리즘·구현 노출: $resolver", resolver.isEmpty())
    }

    @Test fun `진입점 인터페이스마다 가짜 구현이 있다`() {
        val interfaces = mapOf(
            "net/plumt/growth/review/ReviewPrompt" to "net/plumt/growth/review/FakeReviewPrompt",
            "net/plumt/growth/review/ReviewLauncher" to "net/plumt/growth/review/FakeReviewLauncher",
            "net/plumt/growth/update/AppUpdater" to "net/plumt/growth/update/FakeAppUpdater",
            "net/plumt/growth/update/ForceUpdateChecker" to "net/plumt/growth/update/FakeForceUpdateChecker",
            "net/plumt/growth/update/PlayUpdateClient" to "net/plumt/growth/update/FakePlayUpdateClient",
        )
        for ((entry, fake) in interfaces) {
            assertTrue("$entry 가 공개 인터페이스가 아니다", publicTypes().any { it.startsWith("public abstract interface class $entry ") })
            assertTrue("$fake 가 $entry 를 구현하지 않는다", publicTypes().any { it.startsWith("public final class $fake : $entry ") })
        }
    }

    // ---- 서드파티 타입: 허용 목록 ----

    private val allowedPrefixes = listOf("java/", "kotlin/", "kotlinx/", "android/", "androidx/", "net/plumt/growth/")

    /** `.api` 의 클래스 이름·상위 타입·멤버 서술자에 나오는 타입 가운데 허용 목록 밖의 것. */
    private fun foreignTypes(lines: List<String>): List<String> {
        val found = LinkedHashSet<String>()
        for (line in lines) {
            if (line.startsWith("public ") && line.endsWith("{") && line.contains(" class ")) {
                found += line.substringAfter(" class ").substringBefore(" ")
                line.substringAfter(" : ", "").removeSuffix(" {").split(", ").filter { it.isNotEmpty() }.forEach { found += it }
            } else {
                Regex("L([A-Za-z0-9_/$]+);").findAll(line).forEach { found += it.groupValues[1] }
            }
        }
        return found.filter { type -> allowedPrefixes.none { type.startsWith(it) } }
    }

    @Test fun `공개 API 의 모든 타입은 플랫폼·표준 라이브러리·이 SDK 것이다 - Play 타입이 나오지 않는다`() {
        for ((module, lines) in dumps) {
            val foreign = foreignTypes(lines)
            assertTrue("$module 의 .api 에 허용 목록 밖 타입이 보인다: $foreign", foreign.isEmpty())
        }
    }

    @Test fun `허용 목록 검사는 다른 벤더 타입을 잡는다`() {
        val synthetic = listOf(
            "public final class net/plumt/growth/Thing : okhttp3/Callback {",
            "\tpublic fun <init> (Lcom/google/android/play/core/review/ReviewManager;Lorg/vendor/Client;)V",
            "\tpublic final fun ok (Ljava/lang/String;Landroid/content/Context;[Lkotlinx/coroutines/Job;)V",
            "}",
        )
        assertEquals(listOf("okhttp3/Callback", "com/google/android/play/core/review/ReviewManager", "org/vendor/Client"), foreignTypes(synthetic))
    }

    // ---- 구현 클래스 노출: .api 의 상속 관계 전체로 본다 ----

    private class Type(val name: String, val kind: String, val supers: List<String>, val members: List<String>)

    private fun parseTypes(lines: List<String>): List<Type> {
        val result = ArrayList<Type>()
        var i = 0
        while (i < lines.size) {
            val header = lines[i]
            if (header.startsWith("public ") && header.endsWith("{") && header.contains(" class ")) {
                val members = lines.drop(i + 1).takeWhile { it != "}" }
                result += Type(
                    name = header.substringAfter(" class ").substringBefore(" "),
                    kind = header.substringBefore(" class "),
                    supers = header.substringAfter(" : ", "").removeSuffix(" {").split(", ").filter { it.isNotEmpty() },
                    members = members,
                )
                i += members.size
            }
            i++
        }
        return result
    }

    // 정적 변환 함수(fromActivityResult·from)가 자기 타입을 돌려주지만 팩토리가 아니라 닫힌 결과 타입인 것
    private val closedWithConverters = setOf("net/plumt/growth/update/PlayUpdateResult", "net/plumt/growth/update/compose/UpdateUiModel")

    /**
     * 공개 인터페이스는 `.api` 에서 자동으로 모으고(손으로 적지 않는다) 상속 사슬 끝까지 따라간다. 이 SDK 의 공개 인터페이스를 직접·간접으로
     * 구현하는 공개 클래스는 그 인터페이스 안에 중첩된 하위 타입(sealed 의 `Failed` 등)이거나 가짜(`Fake*`)뿐이어야 한다.
     */
    private fun implementationLeaks(lines: List<String>): List<String> {
        val types = parseTypes(lines)
        val byName = types.associateBy { it.name }
        val interfaces = types.filter { it.kind.contains("interface") && !it.kind.contains("annotation") }.map { it.name }.toSet()
        fun ancestors(type: Type, seen: MutableSet<String> = LinkedHashSet()): Set<String> {
            for (s in type.supers) if (seen.add(s)) byName[s]?.let { ancestors(it, seen) }
            return seen
        }
        // 열린 인터페이스 = 팩토리를 가진 인터페이스(Companion 에 자기 타입을 돌려주는 함수가 있다). 이 SDK 의 sealed 결과 타입은 팩토리가 없다
        val open = types.filter { it.name.endsWith("\$Companion") }
            .filter { c -> val owner = c.name.removeSuffix("\$Companion"); owner !in closedWithConverters && c.members.any { it.contains("fun ") && it.contains(")L$owner;") } }
            .map { it.name.removeSuffix("\$Companion") }.toSet()
        val leaks = ArrayList<String>()
        for (type in types) {
            if (type.kind.contains("interface")) continue
            val entries = ancestors(type).filter { it in interfaces }
            if (entries.isEmpty()) continue
            val nested = entries.any { it !in open && type.name.startsWith("$it$") }
            if (!nested && !type.name.substringAfterLast('/').startsWith("Fake")) leaks += "${type.name} ($entries)"
        }
        return leaks
    }

    @Test fun `진입점을 구현하는 공개 클래스는 가짜와 중첩 하위 타입뿐이다`() {
        val combined = allLines
        assertTrue("구현 클래스가 공개됐다: ${implementationLeaks(combined)}", implementationLeaks(combined).isEmpty())
        // 점검 대상이 비어 있지 않다 — 공개 인터페이스를 자동으로 모은다
        assertTrue(parseTypes(combined).count { it.kind.contains("interface") && it.name.startsWith("net/plumt/growth/") } >= 30)
    }

    @Test fun `검사기는 간접 구현·이름 규칙 밖 구현·열린 인터페이스 안의 구현을 잡는다`() {
        val synthetic = listOf(
            "public abstract interface class net/plumt/growth/NewEntry {",
            "}",
            "public abstract interface class net/plumt/growth/Sub : net/plumt/growth/NewEntry {",
            "}",
            "public class net/plumt/growth/Base : net/plumt/growth/Sub {",
            "}",
            "public final class net/plumt/growth/Leaf : net/plumt/growth/Base {",
            "}",
            "public final class net/plumt/growth/FakeNew : net/plumt/growth/NewEntry {",
            "}",
            "public final class net/plumt/growth/NewEntry\$Success : net/plumt/growth/NewEntry {",
            "}",
            // 열린 인터페이스(팩토리 있음) 안에 중첩한 구현은 잡는다
            "public abstract interface class net/plumt/growth/Open {",
            "}",
            "public final class net/plumt/growth/Open\$Companion {",
            "\tpublic final fun create ()Lnet/plumt/growth/Open;",
            "}",
            "public final class net/plumt/growth/Open\$Default : net/plumt/growth/Open {",
            "}",
        )
        val leaks = implementationLeaks(synthetic).map { it.substringBefore(" (") }
        assertEquals(listOf("net/plumt/growth/Base", "net/plumt/growth/Leaf", "net/plumt/growth/Open\$Default"), leaks)
    }

    @Test fun `진입점 인터페이스에는 팩토리가 있다`() {
        fun companion(module: String, type: String) =
            dumps.getValue(module).dropWhile { !it.startsWith("public final class net/plumt/growth/$type\$Companion") }.takeWhile { it != "}" }
        assertTrue(companion("review", "review/ReviewPrompt").any { it.contains("create (Landroid/content/Context;Lnet/plumt/growth/review/ReviewPromptConfig;)") })
        assertTrue(companion("update", "update/AppUpdater").any { it.contains("create (Landroid/content/Context;Lnet/plumt/growth/update/AppUpdaterConfig;)") })
        assertTrue(companion("update", "update/ForceUpdateChecker").any { it.contains("create (Landroid/content/Context;Lnet/plumt/growth/update/ForceUpdateConfig;)") })
        assertTrue(companion("update", "update/PlayUpdateClient").any { it.contains("create (Landroid/content/Context;)") })
    }

    @Test fun `시간이 걸리는 진입점은 콜백 형태도 준다`() {
        fun members(module: String, type: String) =
            dumps.getValue(module).dropWhile { !it.startsWith("public abstract interface class net/plumt/growth/$type ") }.takeWhile { it != "}" }
        assertTrue(members("review", "review/ReviewPrompt").any { it.contains("maybeRequest (Landroid/app/Activity;Lnet/plumt/growth/review/ReviewCallback;)Lnet/plumt/growth/review/ReviewCallHandle;") })
        assertTrue(members("update", "update/AppUpdater").any { it.contains("check (Lnet/plumt/growth/update/UpdateCallback;)Lnet/plumt/growth/update/UpdateCallHandle;") })
        assertTrue(members("update", "update/ForceUpdateChecker").any { it.contains("check (Lnet/plumt/growth/update/UpdateCallback;)") })
    }
}
