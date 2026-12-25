package top.ccbase.campus.school

import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import top.ccbase.campus.data.local.CampusDb
import top.ccbase.campus.data.local.Meta

/**
 * 培养方案完成情况（学分进度）—— 教务「培养方案 → 培养方案完成情况」页的快照。
 *
 * 数据就在那一页的 `var model = {…}` 里：`'requireInfo':{'credits':157}` 是方案要求总学分，
 * `'completionSummary':{…'passedCredits':4,'takingCredits':26,'failedCredits':153…}` 是分项。
 * 页面是 850KB 的 HTML，**只在 WebView 里就地取数**（同源 fetch + 字符串切片，不 eval），
 * 只把几个数字带回 App —— 不落整页、不传服务器。
 *
 * 口径：passed = 已通过；taking = 在读（本学期在修）；failed = 还没拿到的（含没修过的）；
 * 所以「还差」= require − passed，不要把 failed 当「挂科」显示（它不是挂科数）。
 */
@Serializable
data class SchoolProgram(
    val requireCredits: Double? = null,
    val passedCredits: Double? = null,
    val takingCredits: Double? = null,
    val failedCredits: Double? = null,
    val recognizedCredits: Double? = null,
) {
    /** 还差多少学分（方案要求 − 已通过）。缺数就不算，别拿 0 冒充。 */
    val remainingCredits: Double?
        get() = requireCredits?.let { r -> passedCredits?.let { p -> (r - p).coerceAtLeast(0.0) } }

    val isEmpty: Boolean get() = requireCredits == null && passedCredits == null
}

private val progJson = Json { ignoreUnknownKeys = true; isLenient = true }

/**
 * 从 WebView 带回来的那串小 JSON 里读数字。**纯函数**，喂假数据就能验。
 * 字段缺 / 不是数字 → null（不用 0 顶替）。
 */
fun parseProgram(raw: String?): SchoolProgram? {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty() || text == "null") return null
    val p = runCatching { progJson.decodeFromString(SchoolProgram.serializer(), text) }.getOrNull() ?: return null
    return p.takeUnless { it.isEmpty }
}

object SchoolProgramCache {
    const val K = "eams_program"
    const val K_AT = "eams_program_at"

    suspend fun load(db: CampusDb): SchoolProgram? =
        runCatching { progJson.decodeFromString(SchoolProgram.serializer(), db.dao().metaGet(K).orEmpty()) }
            .getOrNull()?.takeUnless { it.isEmpty }

    suspend fun updatedAt(db: CampusDb): String? = db.dao().metaGet(K_AT)

    suspend fun save(db: CampusDb, raw: String?, at: LocalDate = LocalDate.now()): Boolean {
        val parsed = parseProgram(raw) ?: return false
        db.dao().metaPut(Meta(K, progJson.encodeToString(SchoolProgram.serializer(), parsed)))
        db.dao().metaPut(Meta(K_AT, at.toString()))
        return true
    }
}

/**
 * 在已登录的教务页里抓「培养方案完成情况」里那几个数字，结果放 `window.__eamsProgram`。
 *
 * 为什么不用 `eval`：那页 850KB 的 `var model` 是 JS 字面量，eval 等于把学校页面内容当代码执行；
 * 这里只做字符串切片 + 正则，只认数字。
 */
internal object SchoolProgramExtraction {
    const val PAGE = "/student/for-std/program-completion-preview"

    val script = """
        (function(){
          window.__eamsProgram=null; window.__eamsProgramError=null;
          try{
            fetch('$PAGE',{credentials:'same-origin',headers:{'Accept':'text/html'}})
              .then(function(r){ if(!r.ok) throw new Error('HTTP '+r.status); return r.text(); })
              .then(function(h){
                try{
                  var j=h.indexOf("'completionSummary':");
                  if(j<0) throw new Error('没找到培养方案完成情况');
                  var cs=h.substr(j,800);
                  function num(seg,key){
                    var m=new RegExp("'"+key+"'[ ]*:[ ]*(-?[0-9]+(?:\\.[0-9]+)?)").exec(seg);
                    return m?parseFloat(m[1]):null;
                  }
                  var out={
                    passedCredits:num(cs,'passedCredits'),
                    takingCredits:num(cs,'takingCredits'),
                    failedCredits:num(cs,'failedCredits'),
                    recognizedCredits:num(cs,'recognizedCredits')
                  };
                  var p=h.indexOf("'program':");
                  if(p>=0){
                    var pg=h.substr(p,8000);
                    var m=/requireInfo'[ ]*:[ ]*\{'credits'[ ]*:[ ]*(-?[0-9]+(?:\.[0-9]+)?)/.exec(pg);
                    if(m) out.requireCredits=parseFloat(m[1]);
                  }
                  window.__eamsProgram=JSON.stringify(out);
                }catch(e){ window.__eamsProgramError=String((e&&e.message)||e); }
              })
              .catch(function(e){ window.__eamsProgramError=String((e&&e.message)||e); });
          }catch(e){ window.__eamsProgramError=String(e); }
        })()
    """.trimIndent()
}
