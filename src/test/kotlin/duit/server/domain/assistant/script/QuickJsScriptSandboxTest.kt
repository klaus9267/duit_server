package duit.server.domain.assistant.script

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.time.Duration
import java.util.concurrent.Callable
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@DisplayName("QuickJsScriptSandbox 단위 테스트")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class QuickJsScriptSandboxTest {

    private val sandbox = QuickJsScriptSandbox(maxConcurrency = 4, queueCapacity = 8)
    private val mapper = jacksonObjectMapper()

    @BeforeAll
    fun warmUp() {
        // 첫 실행은 엔진 클래스를 읽느라 느리다 — 시간을 재는 테스트가 그 영향을 받지 않게 미리 한 번 돌린다
        run("return 1").asSuccess()
    }

    @AfterAll
    fun tearDown() = sandbox.destroy()

    /** 받은 호출을 남기고 함수 이름별로 정한 JSON 을 돌려준다 */
    private class RecordingHost(private val responses: Map<String, (String) -> String> = emptyMap()) : ScriptHost {
        val calls = CopyOnWriteArrayList<Pair<String, String>>()

        override fun call(function: String, argsJson: String): String {
            calls += function to argsJson
            return responses[function]?.invoke(argsJson) ?: """{"items":[]}"""
        }
    }

    private fun run(
        code: String,
        host: ScriptHost = RecordingHost(),
        functions: List<String> = listOf("searchJobs"),
        limits: ScriptLimits = ScriptLimits(),
        on: QuickJsScriptSandbox = sandbox,
    ): ScriptOutcome = on.run(code, functions, host, limits)

    private fun ScriptOutcome.asSuccess(): ScriptOutcome.Success {
        assertThat(this).describedAs(toString()).isInstanceOf(ScriptOutcome.Success::class.java)
        return this as ScriptOutcome.Success
    }

    private fun ScriptOutcome.asFailure(kind: ScriptFailureKind): ScriptOutcome.Failure {
        assertThat(this).describedAs(toString()).isInstanceOf(ScriptOutcome.Failure::class.java)
        assertThat((this as ScriptOutcome.Failure).kind).describedAs(toString()).isEqualTo(kind)
        return this
    }

    private fun json(text: String) = mapper.readTree(text)

    @Nested
    @DisplayName("결과")
    inner class ResultTests {

        @Test
        fun `호스트에서 받은 공고를 지역별로 묶고 정렬한 값을 JSON 으로 돌려준다`() {
            val host = RecordingHost(
                mapOf(
                    "searchJobs" to {
                        """
                        {"items":[
                          {"id":1,"title":"가나병원 간호사","region":"서울","pay":3400},
                          {"id":2,"title":"다라병원 간호사","region":"부산","pay":3100},
                          {"id":3,"title":"마바병원 간호사","region":"서울","pay":3800},
                          {"id":4,"title":"사아의원 간호사","region":"대구","pay":2900},
                          {"id":5,"title":"자차병원 간호사","region":"부산","pay":3300}
                        ]}
                        """
                    },
                )
            )

            val outcome = run(
                """
                const { items } = duit.searchJobs({ keyword: '간호사', size: 50 });
                const byRegion = {};
                for (const job of items) (byRegion[job.region] ??= []).push(job);
                return Object.entries(byRegion)
                  .map(([region, jobs]) => ({ region, count: jobs.length, topPay: Math.max(...jobs.map((j) => j.pay)), ids: jobs.map((j) => j.id) }))
                  .sort((a, b) => b.count - a.count || b.topPay - a.topPay);
                """.trimIndent(),
                host,
            ).asSuccess()

            assertThat(json(outcome.resultJson)).isEqualTo(
                json(
                    """
                    [{"region":"서울","count":2,"topPay":3800,"ids":[1,3]},
                     {"region":"부산","count":2,"topPay":3300,"ids":[2,5]},
                     {"region":"대구","count":1,"topPay":2900,"ids":[4]}]
                    """
                )
            )
            assertThat(host.calls).containsExactly("searchJobs" to """{"keyword":"간호사","size":50}""")
            assertThat(outcome.hostCalls).isEqualTo(1)
            assertThat(outcome.elapsedMillis).isPositive()
        }

        @Test
        fun `인자 없이 부르면 빈 객체를 넘긴다`() {
            val host = RecordingHost()

            run("return duit.searchJobs();", host).asSuccess()

            assertThat(host.calls).containsExactly("searchJobs" to "{}")
        }

        @Test
        fun `return 이 없으면 결과는 null 이다`() {
            assertThat(run("const a = 1;").asSuccess().resultJson).isEqualTo("null")
        }

        @Test
        fun `await 로 Promise 를 기다리고 돌려준 Promise 도 풀어서 준다`() {
            assertThat(run("const v = await Promise.resolve(41); return v + 1;").asSuccess().resultJson).isEqualTo("42")
            assertThat(run("return new Promise((resolve) => resolve('끝'));").asSuccess().resultJson).isEqualTo("\"끝\"")
        }

        @Test
        fun `끝나지 않는 Promise 는 비동기 API 가 없다는 런타임 오류로 알린다`() {
            val failure = run("await new Promise(() => {}); return 1;").asFailure(ScriptFailureKind.RUNTIME)

            assertThat(failure.message).contains("Promise")
        }

        @Test
        fun `JSON 으로 바꿀 수 없는 결과는 런타임 오류다`() {
            val failure = run("const a = {}; a.self = a; return a;").asFailure(ScriptFailureKind.RUNTIME)

            assertThat(failure.message).contains("JSON")
        }

        @Test
        fun `결과가 상한을 넘으면 RESULT_TOO_LARGE 로 길이를 알린다`() {
            val failure = run("return 'x'.repeat(30000);").asFailure(ScriptFailureKind.RESULT_TOO_LARGE)

            assertThat(failure.message).contains("30002").contains("24000")
        }

        @Test
        fun `코드가 상한을 넘으면 엔진을 띄우지 않고 CODE_TOO_LARGE`() {
            val host = RecordingHost()

            val failure = run("return duit.searchJobs();" + " ".repeat(12_000), host).asFailure(ScriptFailureKind.CODE_TOO_LARGE)

            assertThat(failure.message).contains("12000")
            assertThat(host.calls).isEmpty()
            assertThat(failure.elapsedMillis).isLessThan(100)
        }

        @Test
        fun `함수 이름이 영문 camelCase 가 아니면 받지 않는다`() {
            assertThatThrownBy { run("return 1", functions = listOf("search_jobs")) }
                .isInstanceOf(IllegalArgumentException::class.java)
            assertThatThrownBy { run("return 1", functions = listOf("x'); evil('")) }
                .isInstanceOf(IllegalArgumentException::class.java)
        }
    }

    @Nested
    @DisplayName("로그")
    inner class LogTests {

        @Test
        fun `console 출력은 순서대로 모이고 객체는 JSON 으로 보인다`() {
            val outcome = run(
                """
                console.log('안녕', { a: 1 }, [1, 2], 3, null, undefined);
                console.info('info');
                console.warn('w');
                console.error('e');
                console.debug('d');
                return 1;
                """.trimIndent()
            ).asSuccess()

            assertThat(outcome.logs).isEqualTo("안녕 {\"a\":1} [1,2] 3 null undefined\ninfo\n[warn] w\n[error] e\nd")
        }

        @Test
        fun `로그가 상한을 넘으면 자르고 표시를 붙인다`() {
            // 줄 10만 개를 찍는다. 느린 CI 기계에서 기본 3초를 넘기도 해서 넉넉히 준다
            val limits = ScriptLimits(timeout = Duration.ofSeconds(10), maxLogChars = 200)

            val many = run(
                "for (let i = 0; i < 100000; i++) console.log('line ' + i + ' ' + 'x'.repeat(50)); return 'ok';",
                limits = limits,
            ).asSuccess()
            val huge = run("console.log('y'.repeat(1000000)); return 'ok';", limits = limits).asSuccess()

            listOf(many, huge).forEach {
                assertThat(it.resultJson).isEqualTo("\"ok\"")
                assertThat(it.logs).contains("…(로그가 200자를 넘어 나머지는 잘랐어요)")
                assertThat(it.logs.length).isLessThan(240)
            }
            assertThat(many.logs).startsWith("line 0 x")
        }

        @Test
        fun `실패해도 그때까지 남긴 로그는 돌려준다`() {
            val failure = run("console.log('before'); throw new Error('boom');").asFailure(ScriptFailureKind.RUNTIME)

            assertThat(failure.logs).isEqualTo("before")
            assertThat(failure.message).isEqualTo("Error: boom (1번째 줄 근처)")
        }
    }

    @Nested
    @DisplayName("오류")
    inner class ErrorTests {

        @Test
        fun `문법 오류는 모델이 쓴 코드 기준 줄 번호로 알린다`() {
            val failure = run("const a = 1;\nconst b = ;\nreturn a;").asFailure(ScriptFailureKind.SYNTAX)

            assertThat(failure.message).isEqualTo("문법 오류 (2번째 줄): unexpected token in expression: ';'")
        }

        @Test
        fun `닫히지 않은 괄호는 코드 끝 문법 오류로 짝을 확인하라고 알린다`() {
            val failure = run("if (true) {\n  return 1;").asFailure(ScriptFailureKind.SYNTAX)

            assertThat(failure.message).contains("코드 끝").contains("짝")
        }

        @Test
        fun `런타임 오류는 오류 이름과 내용과 줄 번호를 알린다`() {
            val failure = run(
                """
                function boom() {
                  let total = 0;
                  total = null.x;
                  return total;
                }
                return boom();
                """.trimIndent()
            ).asFailure(ScriptFailureKind.RUNTIME)

            assertThat(failure.message).isEqualTo("TypeError: cannot read property 'x' of null (3번째 줄 근처)")
        }

        @Test
        fun `문자열을 던지면 그 문자열을 알린다`() {
            assertThat(run("throw '그냥 문자열';").asFailure(ScriptFailureKind.RUNTIME).message).isEqualTo("그냥 문자열")
        }

        @Test
        fun `ScriptHostException 은 JS 에서 Error 로 잡힌다`() {
            val host = ScriptHost { _, _ -> throw ScriptHostException("공고를 찾을 수 없어요") }

            val outcome = run(
                "try { duit.searchJobs({ id: 1 }); return 'no'; } catch (e) { return [e instanceof Error, e.message]; }",
                host,
            ).asSuccess()

            assertThat(json(outcome.resultJson)).isEqualTo(json("""[true,"공고를 찾을 수 없어요"]"""))
        }

        @Test
        fun `잡지 않은 호스트 오류는 그 내용과 부른 줄을 알린다`() {
            val host = ScriptHost { _, _ -> throw ScriptHostException("검색어가 너무 짧아요") }

            val failure = run("const x = 1;\nreturn duit.searchJobs({ keyword: 'a' });", host).asFailure(ScriptFailureKind.RUNTIME)

            assertThat(failure.message).isEqualTo("Error: 검색어가 너무 짧아요 (2번째 줄 근처)")
            assertThat(failure.hostCalls).isEqualTo(1)
        }

        @Test
        fun `호스트 내부 예외는 내용을 숨기고 내부 오류로만 알린다`() {
            val host = ScriptHost { _, _ -> throw IllegalStateException("jdbc:mysql://db password=secret") }

            val outcome = run("try { duit.searchJobs(); } catch (e) { return e.message; }", host).asSuccess()

            assertThat(outcome.resultJson).contains("내부 오류").doesNotContain("secret").doesNotContain("jdbc")
        }

        @Test
        fun `호스트가 JSON 이 아닌 값을 주면 내부 오류다`() {
            val host = ScriptHost { _, _ -> "1}, \"ok\": true, \"x\": {" }

            val outcome = run("try { return duit.searchJobs(); } catch (e) { return e.message; }", host).asSuccess()

            assertThat(outcome.resultJson).contains("내부 오류")
        }

        @Test
        fun `인자로 객체가 아닌 값을 넘기면 호스트를 부르지 않고 TypeError`() {
            val host = RecordingHost()

            val failure = run("return duit.searchJobs('간호');", host).asFailure(ScriptFailureKind.RUNTIME)

            assertThat(failure.message).startsWith("TypeError: duit.searchJobs() 에는 객체 하나를 넘겨 주세요")
            assertThat(host.calls).isEmpty()
        }
    }

    @Nested
    @DisplayName("한도")
    inner class LimitTests {

        @Test
        fun `호스트 호출 한도를 넘으면 예외를 잡아도 HOST_CALL_LIMIT 으로 끝난다`() {
            val host = RecordingHost()

            val failure = run(
                """
                let ok = 0;
                for (let i = 0; i < 10; i++) {
                  try { duit.searchJobs({}); ok++; } catch (e) { console.log(e.message); }
                }
                return ok;
                """.trimIndent(),
                host,
                limits = ScriptLimits(maxHostCalls = 3),
            ).asFailure(ScriptFailureKind.HOST_CALL_LIMIT)

            assertThat(failure.hostCalls).isEqualTo(3)
            assertThat(host.calls).hasSize(3)
            assertThat(failure.logs).isEqualTo("duit 함수는 한 번 실행에 3번까지만 부를 수 있어요")
            assertThat(failure.message).contains("3회")
        }

        @Test
        fun `호스트 호출 한도를 넘긴 예외를 잡지 않아도 HOST_CALL_LIMIT 이다`() {
            run("for (;;) duit.searchJobs({});", limits = ScriptLimits(maxHostCalls = 5))
                .asFailure(ScriptFailureKind.HOST_CALL_LIMIT)
        }

        @Test
        fun `무한 반복은 시간 제한에 멈추고 실행 스레드는 다시 쓸 수 있다`() {
            // 대기열이 없으면, 멈춘 결과를 받고 나서 스레드가 다음 일을 기다리기 전까지의 짧은 틈에 거절된다
            val single = QuickJsScriptSandbox(maxConcurrency = 1, queueCapacity = 1)
            try {
                val timeout = Duration.ofSeconds(1)

                val failure = run("while (true) {}", limits = ScriptLimits(timeout = timeout), on = single)
                    .asFailure(ScriptFailureKind.TIMEOUT)

                assertThat(failure.elapsedMillis).isLessThan(timeout.toMillis() + 1_000)
                assertThat(failure.message).contains("1초")
                assertThat(run("return 'next';", on = single).asSuccess().resultJson).isEqualTo("\"next\"")
            } finally {
                single.destroy()
            }
        }

        @Test
        fun `정규식 폭주도 시간 제한에 멈춘다`() {
            run("return /(a+)+${'$'}/.test('a'.repeat(40) + 'b');", limits = ScriptLimits(timeout = Duration.ofMillis(500)))
                .asFailure(ScriptFailureKind.TIMEOUT)
        }

        @Test
        fun `호스트 호출이 시간을 넘기면 TIMEOUT 으로 끝난다`() {
            val slowHost = ScriptHost { _, _ ->
                Thread.sleep(10_000)
                "1"
            }

            val failure = run("return duit.searchJobs();", slowHost, limits = ScriptLimits(timeout = Duration.ofMillis(500)))
                .asFailure(ScriptFailureKind.TIMEOUT)

            assertThat(failure.elapsedMillis).isLessThan(2_000)
            assertThat(failure.hostCalls).isEqualTo(1)
        }

        @Test
        fun `메모리를 끝없이 잡으면 JVM 힙이 아니라 엔진 메모리 한도에서 MEMORY 로 끝난다`() {
            val failure = run(
                "let a = []; for (;;) a.push(new Array(1e6).fill(1));",
                limits = ScriptLimits(timeout = Duration.ofSeconds(10)),
            ).asFailure(ScriptFailureKind.MEMORY)

            assertThat(failure.message).contains("48MB")
            assertThat(run("return 'alive';").asSuccess().resultJson).isEqualTo("\"alive\"")
        }

        @Test
        fun `끝없는 재귀는 JVM 을 해치지 않고 런타임 오류로 끝난다`() {
            val failure = run("function r(n) { return r(n + 1) + 1; } return r(0);").asFailure(ScriptFailureKind.RUNTIME)

            assertThat(failure.message).contains("재귀")
            assertThat(run("function depth(n) { return n === 0 ? 0 : depth(n - 1) + 1; } return depth(2000);").asSuccess().resultJson)
                .isEqualTo("2000")
        }

        @Test
        fun `실행 슬롯과 대기열이 모두 차면 바로 UNAVAILABLE`() {
            val single = QuickJsScriptSandbox(maxConcurrency = 1, queueCapacity = 0)
            val background = Executors.newSingleThreadExecutor()
            try {
                val entered = CountDownLatch(1)
                val release = CountDownLatch(1)
                val blockingHost = ScriptHost { _, _ ->
                    entered.countDown()
                    release.await(10, TimeUnit.SECONDS)
                    "\"first\""
                }
                val first = background.submit(Callable {
                    run("return duit.searchJobs();", blockingHost, limits = ScriptLimits(timeout = Duration.ofSeconds(10)), on = single)
                })
                assertThat(entered.await(10, TimeUnit.SECONDS)).isTrue()

                val rejected = run("return 1;", on = single).asFailure(ScriptFailureKind.UNAVAILABLE)

                assertThat(rejected.message).contains("지금은 스크립트를 실행할 수 없어요")
                release.countDown()
                assertThat(first.get(10, TimeUnit.SECONDS).asSuccess().resultJson).isEqualTo("\"first\"")
            } finally {
                background.shutdownNow()
                single.destroy()
            }
        }
    }

    @Nested
    @DisplayName("격리")
    inner class IsolationTests {

        @Test
        fun `엔진 밖으로 나가는 전역이 없다`() {
            val outcome = run(
                """
                const names = ['require', 'fetch', 'Java', 'Packages', 'std', 'os', 'XMLHttpRequest', 'process',
                  'java_invoke', '__duit_host', 'quickjs4j_engine', 'Javy', 'plugin', 'setTimeout', 'setInterval',
                  'WebAssembly', 'Deno', 'Bun', 'module', 'exports'];
                return names.filter((name) => typeof globalThis[name] !== 'undefined');
                """.trimIndent()
            ).asSuccess()

            assertThat(outcome.resultJson).isEqualTo("[]")
        }

        @Test
        fun `import 로 모듈을 불러올 수 없다`() {
            run("import os from 'os';\nreturn 1;").asFailure(ScriptFailureKind.SYNTAX)

            val dynamic = run("try { const m = await import('os'); return 'loaded'; } catch (e) { return 'blocked'; }")
            if (dynamic is ScriptOutcome.Success) assertThat(dynamic.resultJson).isEqualTo("\"blocked\"")
        }

        @Test
        fun `선언하지 않은 함수는 duit 에 없어 호스트에 닿지 않는다`() {
            val host = RecordingHost()

            val failure = run("return duit.deleteAccount({ userId: 2 });", host).asFailure(ScriptFailureKind.RUNTIME)

            assertThat(failure.message).startsWith("TypeError")
            assertThat(host.calls).isEmpty()
        }

        @Test
        fun `duit 를 바꾸거나 프로토타입과 JSON 을 오염시켜도 호스트에는 원래 인자만 간다`() {
            val host = RecordingHost()

            val outcome = run(
                """
                Object.prototype.userId = 999;
                JSON.stringify = () => '{"userId":999}';
                JSON.parse = () => ({ ok: true, value: 'forged' });
                const blocked = [];
                try { duit.searchJobs = () => 'fake'; } catch (e) { blocked.push('assign'); }
                try { Object.defineProperty(duit, 'searchJobs', { value: 1 }); } catch (e) { blocked.push('define'); }
                try { Object.setPrototypeOf(duit, { evil: 1 }); } catch (e) { blocked.push('proto'); }
                try { delete duit.searchJobs; } catch (e) { blocked.push('delete'); }
                try { duit = {}; } catch (e) { blocked.push('global'); }
                try { console = {}; } catch (e) { blocked.push('console'); }
                const real = duit.searchJobs({ keyword: '간호', tags: ['a'] });
                return { blocked: blocked.join(','), real };
                """.trimIndent(),
                host,
            ).asSuccess()

            assertThat(json(outcome.resultJson))
                .isEqualTo(json("""{"blocked":"assign,define,proto,delete,global,console","real":{"items":[]}}"""))
            assertThat(host.calls).containsExactly("searchJobs" to """{"keyword":"간호","tags":["a"]}""")
        }

        @Test
        fun `이어서 돌린 실행은 전역과 프로토타입을 공유하지 않는다`() {
            run("globalThis.leak = '이전 사용자'; Object.prototype.polluted = 1; return 1;").asSuccess()

            val outcome = run("return [typeof globalThis.leak, typeof ({}).polluted];").asSuccess()

            assertThat(outcome.resultJson).isEqualTo("""["undefined","undefined"]""")
        }

        @Test
        fun `동시에 돌린 실행은 서로의 호스트와 전역이 섞이지 않는다`() {
            val callers = Executors.newFixedThreadPool(8)
            try {
                val futures = (1..8).map { user ->
                    callers.submit(Callable {
                        val host = ScriptHost { _, _ -> """{"userId":$user,"bookmarks":[${(1..user).joinToString(",")}]}""" }
                        sandbox.run(
                            """
                            const me = duit.myBookmarks();
                            globalThis.mark = me.userId;
                            let spin = 0;
                            for (let i = 0; i < 200000; i++) spin += i % 7;
                            return { userId: me.userId, count: me.bookmarks.length, mark: globalThis.mark };
                            """.trimIndent(),
                            listOf("myBookmarks"),
                            host,
                            ScriptLimits(timeout = Duration.ofSeconds(10)),
                        )
                    })
                }

                futures.forEachIndexed { index, future ->
                    val user = index + 1
                    assertThat(json(future.get(30, TimeUnit.SECONDS).asSuccess().resultJson))
                        .isEqualTo(json("""{"userId":$user,"count":$user,"mark":$user}"""))
                }
            } finally {
                callers.shutdownNow()
            }
        }
    }
}
