package duit.server.domain.job.reading

/**
 * 공고가 요구하는 경력. 경력 칸이 "신입" 이어도 자격 칸에 "임상경력 3년 이상" 이 있을 수 있어 여러 칸을 함께 읽는다.
 * 앱의 `job_requirements.dart` 에서 경력에 영향을 주는 규칙만 옮겼다 (자격·우대 목록을 화면에 다듬어 보여 주는 규칙은 앱에 있다).
 */
internal data class CareerRequirements(
    val career: CareerTerms?,
    /** 업무 내용이 [career] 와 다르게 말하는 부분. [career] 가 받는 신입을 받지 않거나, 받지 않는 신입을 받는다고 적은 글 */
    val otherwise: String?,
) {
    companion object {
        fun parse(
            career: String,
            certificate: String,
            major: String,
            language: String,
            computer: String,
            preference: String,
            otherPreference: String,
            duties: String,
        ): CareerRequirements {
            val (needs, helpsToo) = apart(certificate)
            // 하나만 갖추면 되는 조건을 목록으로 읽으면 모두 요구하는 것이 된다
            val isText = JobText.isProse(needs) || anyOf.found(needs)
            val (sorted, preferredByLicence) =
                if (isText) emptyList<String>() to emptyList() else sort(needs, words = "$otherPreference\n$duties")
            val required = sorted.filterNot(elsewhere::found)

            var asksFor = CareerTerms.parse(career)
            val asking = if (isText) careerIn(needs) else careerForAll(required)
            if (asking != null && asksFor?.length == null && asksFor?.kind != CareerKind.BOTH) {
                asksFor = CareerTerms(CareerKind.EXPERIENCED, length = asking)
            }

            // "신입" 은 자리 이름일 뿐이고 일해 본 사람도 반긴다
            if (asksFor?.kind == CareerKind.NEWCOMERS) {
                val preferred = preferredByLicence + preferences(major, language, computer, helpsToo, preference, otherPreference)
                if (preferred.any(::isAboutExperience)) asksFor = CareerTerms(CareerKind.BOTH)
            }
            return CareerRequirements(asksFor, otherwise(asksFor, duties.replace('\r', '\n')))
        }

        // "수술팀: 임상경력 3년 이상 필수" 가 우대 칸에 있으면 우대가 아니다
        private fun isAboutExperience(item: String): Boolean =
            experience.found(item) && !noPreference.found(item) && !item.endsWith("필수") && !ageLimit.found(item)

        private val experience = appRegex("경력|근무.*경험")

        /** 우대한다고 적은 것들 */
        private fun preferences(
            major: String,
            language: String,
            computer: String,
            helpsToo: String,
            preference: String,
            otherPreference: String,
        ): List<String> {
            val preferred = mutableListOf<String>()
            majors.findAll(major).mapTo(preferred) { "${it.group(1)} 전공" }
            preferred += JobText.items(language)
            val (programs, otherPrograms) = JobText.other(computer)
            preferred += JobText.items(programs) + JobText.items(otherPrograms)

            fun prefer(item: String, isLine: Boolean = false) {
                val plain = item.replaceFirst(moreElsewhere, "")
                if (elsewhere.found(plain)) return
                val said = withoutPraise(plain)
                if (sentence.found(said)) return
                val parts = if (isLine) JobText.items(plain).map(::withoutPraise) else emptyList()
                // "취업지원대상자, 장애인" 은 나누고 "복지시설, 요양시설 등 근무자" 는 나누지 않는다
                val isList = parts.all { it.length <= 20 && person.found(it) }
                if (isLine && isList) preferred += parts else preferred += said
            }

            JobText.items(helpsToo, separators = ";\n").takeIf { it.size <= 1 }?.forEach { prefer(it) }
            itemsOf(preference).forEach { prefer(it) }
            if (!isAboutPerks(otherPreference) && !JobText.isProse(otherPreference)) {
                JobText.items(bySentence(otherPreference), separators = ";\n").forEach { prefer(it, isLine = true) }
            }
            return preferred
        }

        private val majors = appRegex("""([^\s()]+)\s*(?=\(학과|$)""")
        private val person = appRegex("""[자증험력인민]$""")

        /** "호스피스전문간호사, …, 3년 이상 경력 간호사 중 최소 1가지 기준" */
        private val anyOf = appRegex("""중\s*(?:최소\s*|어느\s*)?(?:하나|한\s*가지|1\s*(?:가지|개|항목)|택\s*1)""")

        private fun otherwise(career: CareerTerms?, duties: String): String? {
            if (career == null || career.kind == CareerKind.BOTH) return null
            val matches = if (career.takesNewcomers) {
                needsCareer.findAllFrom(duties) { !newcomersNamed.found(duties.lineBefore(it)) }
                    .filterNot { isAmongHelps(duties, it) }
                    .toList()
            } else {
                takesNewcomers.findAll(duties).toList()
            }
            if (matches.isEmpty()) return null
            // "경력 7년 이상" 이 그 위의 "경력필수 사항" 보다 많이 말해 준다
            return JobText.quote(duties, matches.firstOrNull { digit.found(it.value) } ?: matches.first())
        }

        private val digit = appRegex("""\d""")

        /** 앞에 "신입 /" 이 있으면 "경력 1년 이상" 은 둘 중 하나다 */
        private val newcomersNamed = appRegex("신입|신규|무관")

        /** "경력 1년이상", "3년 이상 경력직", "임상경험이 풍부한 자". "경력 1년 이상 우대" 는 아니다 */
        private val needsCareer = appRegex(
            """(?:(?:""" +
                """(?:경력|경험)\s*\(?\s*(?:최소\s*)?\d{1,2}\s*(?:년|개월)\s*이상|""" +
                """\d{1,2}\s*(?:년|개월)\s*이상의?\s*(?:[가-힣]+\s*)?경력(?:자|직|\s*필))""" +
                """(?![^\n]*(?:우대|선호|환영|협의|수당|경우))|""" +
                """(?:경력|경험)이?\s*풍부(?![^\n]*(?:우대|선호|환영))|""" +
                """경력(?:자|직)?\s*(?:필수|만\s*(?:지원|가능)))""",
        )

        /** [match] 가 "우대사항" 아래 목록에 있으면 "경력 1년 이상" 은 우대일 뿐이다 */
        private fun isAmongHelps(text: String, match: MatchResult): Boolean =
            text.substring(0, match.start).split('\n').lastOrNull(heading::found)?.let(helpsNamed::found) ?: false

        private val helpsNamed = appRegex("""우\s*대""")

        /** "[자격요건]", "■ 근무조건", "4. 우 대 :" */
        private val heading = appRegex(
            """^[^가-힣A-Za-z]*(?:우\s*대|자격|지원|응시|필수|모집|채용|담당|업무|근무|급여|""" +
                """전형|제출|접수|복리|복지|혜택|문의|기타)[가-힣\s]{0,6}(?:[^가-힣\sA-Za-z0-9].{0,2})?$""",
        )

        /** "신규 & 경력직", "신규 - 연봉 3,800만원". "신규 개원", "센터장 경력 없어도 가능" 은 아니다 */
        private val takesNewcomers = appRegex(
            """신규\s*(?:간호사)?\s*(?:&|및|또는|[,/·-])\s*(?:경력|연봉|초봉)|""" +
                """(?:신입|신졸|신규(?:\s*간호사)?|초보자?)\s*도?\s*(?:지원\s*)?(?:가능|환영)|""" +
                """(?<!장\s?)경력\s*(?:무관|(?:이\s*)?없어도\s*(?:지원|가능|괜찮))""",
        )

        /** 자격 칸을 그 안의 "[우대]", "- 우대사항 :" 앞과 뒤로 나눈다 */
        private fun apart(certificate: String): Pair<String, String> {
            val heading = helpsHeading.findAll(certificate).toList().singleOrNull() ?: return certificate to ""
            val helps = certificate.substring(heading.end)
            // 그 뒤에 다른 자리의 자격이 이어질 수 있다
            if (needsAgain.found(helps)) return certificate to ""
            return certificate.substring(0, heading.start) to helps
        }

        private val needsAgain = appRegex("""필수|자격|^\s*\d+[.)]""", multiLine = true)
        private val helpsHeading = appRegex(
            """^[\s\-–•·∙ㆍ○◦●□ㅁ■▪※★☆◆◇▶▷>\[<(【『「]*우대\s*(?:사항|조건|요건)?\s*(?:[\])>】』」:：]+|$)""",
            multiLine = true,
        )

        /** "채용공고문 참조" 는 자격이 아니라 볼 곳이다 */
        private val elsewhere = appRegex(
            """(?:참조|참고|확인)\s*(?:(?:하시기|하여\s*주시기|해\s*주시기)?\s*""" +
                """(?:바람|바랍니다)|요망|필요|하세요|해\s*주세요)?$""",
        )

        /** "장애인(보다 자세한 내용은 첨부파일의 공고문을 참조)" */
        private val moreElsewhere =
            appRegex("""\s*[(*※]\s*(?:보다\s*)?(?:자세한|상세한?)[^()]*(?:참조|참고|확인)[^()]*\)?$""")
        private val sentence = appRegex("""(?:니다|[아어해예세]요|같아요|되요)$""")
        private val noPreference = appRegex("""^(?:신[규입]\S*\s*(?:지원\s*)?가능|공통|기타)$|문의\s*[:：]""")
        private val ageLimit = appRegex("""만\s?\d{2}세\s*미만""")

        /** 일부 자리에만 요구하는 것: "수술팀은 임상경력 3년 이상", "신경외과 전담간호사: …" */
        private val forSome = appRegex(
            """^[^:,;(\d]{0,24}(?:팀|실|직|파트|병동|센터|과|PA|SA|[가-힣]\s?간호사|구조사)\s*(?::|[은는]\s)""",
        )

        private val sentenceEnd = appRegex("(?<=[가-힣)])\\.[$BLANKS_IN_LINE]+(?=\\S)")

        private fun bySentence(text: String): String = text.replace(sentenceEnd, "\n")

        /** [text] 의 항목들. 한 자리에 대해 말한 것은 한데 둔다 */
        private fun itemsOf(text: String): List<String> {
            // "관련 부서, 진료협력센터 업무 경력자" 는 하나다
            val lines = bySentence(text).replace(places, "·")
            val isByLine = bulleted.findAll(lines).take(2).count() > 1 ||
                JobText.items(lines, separators = ";\n").any(forSome::found)
            return JobText.items(lines, separators = if (isByLine) ";\n" else ",;\n")
        }

        private val places = appRegex("""(?<=부서|분야|시설|병원|기관)\s*,\s*(?=[^,\n]*(?:경력|경험|근무)자)""")
        private val bulleted = appRegex("""^\s*[-–•·∙ㆍ○◦●□■▪※*]""", multiLine = true)

        /** 모든 간호사에게 요구하는 최소 경력. 일부 자리에만 요구하면 null */
        private fun careerForAll(required: List<String>): String? {
            val asking = required.filter { "경력" in it || "경험" in it }
            // "관련 경력 2년 이상(간호사는 종합병원급 이상 경력 1년 이상 필요)"
            forNurses.find(asking.joinToString("\n"))?.let { return CareerTerms.lengthIn(it.group(1)!!) }

            val lengths = asking.map(CareerTerms::lengthIn)
            if (asking.none(forSome::found)) return lengths.firstOrNull { it != null }
            return if (required.count(forSome::found) > 1 && lengths.toSet().size == 1) lengths.first() else null
        }

        private val forNurses = appRegex("""(?<![가-힣])간호사는\s([^,)]*경력[^,)]*)""")

        /** 기관의 긴 자격 글이 요구하는 경력. 여러 번 말하거나 다른 직종도 다루면 null */
        private fun careerIn(terms: String): String? {
            if (anyOf.found(terms) || otherTrade.found(terms)) return null
            val asked = terms.replace('\r', '\n').split('\n')
                .filter(workedBefore::found)
                .flatMap { line -> atLeast.findAll(line).map { line to it.value } }
            val (line, length) = asked.singleOrNull() ?: return null
            return if (("경력" in line || "경험" in line) && !praise.found(line)) CareerTerms.lengthIn(length) else null
        }

        private val workedBefore = appRegex("경력|경험|근무|재직|종사")
        private val praise = appRegex("우대|선호|가[산점]")
        private val atLeast = appRegex("""(?<!\d)\d{1,2}\s*(?:년(?!제)(?:\s*\d{1,2}\s*개월)?|개월)\s*이상""")
        private val otherTrade = appRegex(
            "조무사|보호사|치료사|병리사|방사선|영양사|약사|구조사|복지사|의사(?!소통)|전산|행정|사무|기술직|기능직",
        )

        /** 자격 칸이 요구하는 것과, 그 칸이나 공고의 다른 글 [words] 이 우대만 하는 것 */
        private fun sort(certificate: String, words: String): Pair<List<String>, List<String>> {
            val (ticked, typed) = JobText.other(certificate)
            val required = mutableListOf<String>()
            val preferred = mutableListOf<String>()
            val others = itemsOf(typed)
            // "영양사, 물리치료사, 작업치료사 우대" 는 셋 다 우대다
            val prefersAll = others.size > 1 && others.last().endsWith("우대") &&
                others.all { trade.found(withoutPraise(it)) }
            for (item in itemsOf(ticked) + others) {
                val plain = item.replace(boxed, "")
                    .replaceFirst(needsNamed, "")
                    .replaceFirst(assistantToo, "")
                    .appTrim()
                when {
                    prefersAll && item in others -> preferred += withoutPraise(plain)
                    plain in licences -> Unit
                    !forSome.found(plain) && asksNothing.found(plain) -> Unit
                    "우대" in plain -> preferred += withoutPraise(plain)
                    "필수" !in typed && isOnlyPreferred(plain, words, isTyped = item in others) -> preferred += named(plain)
                    else -> required += named(plain)
                }
            }
            return required to preferred
        }

        private val trade = appRegex("""^[가-힣]+사$""")
        private val boxed = appRegex("""\s*\(\s*(?:신입[^)]*가능|필수)\s*\)""")
        private val needsNamed = appRegex("""^(?:[\[(<]필수[\])>]\s*|(?:면허|자격)증?\s*(?:필수)?\s*:\s*)""")
        private val assistantToo = appRegex("""(?<=^간호조무사)\s*가능$""")

        /** "성별·나이 무관", "신규 및 경력 간호사", "아래를 모두 충족하는 자" */
        private val asksNothing = appRegex(
            """무관$|무관[(\s]|제한\s*없음|해당\s*없음|신입.*가능|^(?:아래|다음).*충족|""" +
                """^신[규입]\s*(?:및|또는|[,/·&])\s*경력(?:직|자)?\s*(?:간호사)?$""",
        )

        /** [words] 가 자격 [item] 을 우대만 하고 어디서도 요구하지 않는지 */
        private fun isOnlyPreferred(item: String, words: String, isTyped: Boolean): Boolean {
            if ("간호" in item) return false
            val name = if ("운전" in item) {
                if (isTyped) "운전" else """운전\s*면허"""
            } else {
                licenceName.find(item)?.value ?: return false
            }
            val named = appRegex(name)
            // "운전면허 소지 (차량 소지자 우대)" 는 차량을 우대한다
            val lines = words.replace('\r', '\n').split('\n')
                .filter(named::found)
                .map { if ("필수" in it) it else it.replace(aside, "") }
            return lines.any { "우대" in it } && lines.none { "필수" in it }
        }

        private val licenceName = appRegex("""^[가-힣]{3,}?(?=\s*(?:자격|면허)증?)""")
        private val aside = appRegex("""(?<=\s)\([^)]*\)""")

        private val licences = setOf(
            "간호사", "간호조무사", "조산사", "요양보호사", "요양보호사1급", "사회복지사", "응급구조사",
            "물리치료사", "작업치료사", "영양사", "미용사(피부)", "정신건강간호사", "산업위생관리기사",
        )

        /** 우대 칸의 글이 혜택을 적은 것인지 */
        private fun isAboutPerks(text: String): Boolean {
            val lines = JobText.items(text, separators = ";\n")
            val perks = lines.count { perk.found(it) && !quality.found(it) }
            return perks > 0 && perks * 2 >= lines.size
        }

        private val perk = appRegex(
            "지원|수당|포상|휴가|상여|기숙사|통근|출퇴근|유류비|복지|감면|식사|제공|지급|경조|휴양|상조회|생일|동호회",
        )
        private val quality = appRegex(
            "경력|경험|자격|면허|우대|가능|대상|소지|능력|업무|문의|증명|확인|인정|가산|신입|전형|응시|졸업|정년|국가유공자|사회복지사",
        )

        private fun named(item: String): String = item.replaceFirst(mustEnd, "").appTrim()

        private val mustEnd = appRegex("""\s*필수$""")

        /** "요양병원 근무자 우대" → "요양병원 근무자" */
        private fun withoutPraise(item: String): String = item
            .replaceFirst(praiseHeading, "")
            .replace(praiseBoxed, "")
            .replaceFirst(praiseEnd, "")
            // "간호사 자격증 및 경력" 에서 면허는 우대가 아니다
            .replaceFirst(licenceBefore, "")
            .replaceFirst(nothingToSay, "")
            .appTrim()

        private val praiseHeading = appRegex("""^우대\s*(?:사항|조건)\s*(?::\s*|$)""")
        private val praiseBoxed = appRegex("""\s*\(\s*우대\s*\)""")
        private val praiseEnd = appRegex(
            """(?:은|는)?\s*(?:관[계련]\s*법(?:령|률)?에\s*(?:의거(?:하여)?|의해|의하여|따라)\s*)?""" +
                """(?:채용\s*시\s*)?(?:특별\s*)?우대\s*(?:함|합니다)?(?=$|\()""",
        )
        private val licenceBefore =
            appRegex("""^간호사\s*(?:면허|자격)증?\s*(?:및|또는)\s*(?=(?:관련\s*)?경력$)""")
        private val nothingToSay = appRegex("""(?<!.).*해당\s*없음$""")
    }
}
