package duit.server.domain.assistant.script

/**
 * 모델이 쓴 함수 본문을 엔진에 넣을 모듈로 감싼다.
 *
 * 앞부분(prelude)이 엔진이 만든 전역(`java_invoke`, `__duit_host`, `Javy` 등)을 클로저에 숨기고 지운 뒤
 * 얼린 `duit` 와 `console` 만 남긴다. 사용자 코드가 프로토타입이나 `JSON` 을 바꿔도 다리(bridge)는 미리 잡아 둔 원본만 쓴다.
 * 본문은 async 함수로 감싸 `await` 도 쓸 수 있고, 반환값·예외는 호스트 함수(done/fail …)로 한 번만 알린다.
 */
internal class ScriptSource(code: String, functions: List<String>, limits: ScriptLimits) {

    private val prelude = prelude(ScriptJsonCodec.stringArray(functions), limits)

    val text: String = prelude + code + EPILOGUE

    /** 엔진이 앞에 붙이는 줄은 빼고 센 prelude 줄 수 */
    val preludeLines: Int = prelude.count { it == '\n' }

    val userLines: Int = code.lines().size

    companion object {
        const val HOST_MODULE = "__duit_host"

        private const val MAX_TEXT = 2_000

        private fun prelude(names: String, limits: ScriptLimits) = """
const __duit = (() => {
  const g = globalThis, invoke = g.java_invoke, parse = JSON.parse, stringify = JSON.stringify;
  const freeze = Object.freeze, define = Object.defineProperty, isArray = Array.isArray;
  const apply = Reflect.apply, slice = String.prototype.slice, toText = String, Err = Error, TypeErr = TypeError;
  const MAX_RESULT = ${limits.maxResultChars}, MAX_LOG = ${limits.maxLogChars}, MAX_TEXT = $MAX_TEXT;
  for (const name of ['java_invoke', '$HOST_MODULE', 'quickjs4j_engine', 'Javy', 'plugin', 'console']) delete g[name];
  const host = (fn, args) => invoke('$HOST_MODULE', fn, '[' + args + ']');
  const quote = (v) => stringify(toText(v));
  const cut = (s, n) => (s.length > n ? apply(slice, s, [0, n]) : s);
  const call = (name, args) => {
    if (args !== undefined && args !== null && (typeof args !== 'object' || isArray(args))) {
      throw new TypeErr('duit.' + name + '() 에는 객체 하나를 넘겨 주세요 (예: { keyword: "간호" })');
    }
    const reply = parse(host('call', quote(name) + ',' + quote(args === undefined || args === null ? '{}' : stringify(args))));
    if (reply.ok === true) return reply.value;
    throw new Err(reply.error);
  };
  const duit = Object.create(null);
  for (const name of $names) duit[name] = freeze((args) => call(name, args));
  define(g, 'duit', { value: freeze(duit), enumerable: true });
  const show = (v) => {
    if (typeof v === 'string') return v;
    try { const s = stringify(v); if (s !== undefined) return s; } catch (e) {}
    try { return toText(v); } catch (e) { return '[?]'; }
  };
  let logged = 0;
  const logger = (level) => freeze((...items) => {
    if (logged > MAX_LOG) return;
    let line = '';
    for (let i = 0; i < items.length; i++) line += (i > 0 ? ' ' : '') + show(items[i]);
    line = cut(line, MAX_LOG + 1);
    logged += line.length + 1;
    host('log', quote(level) + ',' + quote(line));
  });
  define(g, 'console', { value: freeze({ log: logger('log'), info: logger('info'), debug: logger('debug'), warn: logger('warn'), error: logger('error') }) });
  const fail = (e) => {
    let name = '', message = '', stack = '';
    try {
      if (e !== null && (typeof e === 'object' || typeof e === 'function')) {
        name = e.name === undefined ? '' : toText(e.name);
        message = e.message === undefined ? '' : toText(e.message);
        stack = e.stack === undefined ? '' : toText(e.stack);
      } else message = toText(e);
    } catch (ignored) { message = '알 수 없는 오류'; }
    host('fail', quote(cut(name, 100)) + ',' + quote(cut(message, MAX_TEXT)) + ',' + quote(cut(stack, MAX_TEXT)));
  };
  let started = false;
  const finish = async (main) => {
    if (started) return;
    started = true;
    let value;
    try { value = await main(); } catch (e) { fail(e); return; }
    let json;
    try { json = stringify(value); } catch (e) { host('unserializable', quote(cut(show(e && e.message), MAX_TEXT))); return; }
    if (json === undefined) json = 'null';
    if (json.length > MAX_RESULT) host('tooLarge', quote(json.length));
    else host('done', quote(json));
  };
  return freeze({ finish });
})();
const __duit_main = async function () {
""".trimStart()

        private const val EPILOGUE = "\n};\nawait __duit.finish(__duit_main);\n"
    }
}
