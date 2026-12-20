# Post-research decisions (2026-12-20): read this first

This report is the research evidence collected on 2026-12-18. Where it conflicts with the
decisions below or with `docs/product/kickoff-prompt.md`, the decisions and the kickoff prompt win.

- **Language: the product is written in Java** (Spring AI / MCP Java SDK). The report mentions
  Python: the samsungtvws library and, in plan step 4, a "thin Python server". samsungtvws serves
  only as the protocol reference and, if useful, as a manual diagnostic CLI on the PC. It is not
  product code.
- **Architecture: variant A first, then B.** Variant C (a `claude -p` daemon with local speech
  recognition) is rejected because of Anthropic's terms. Variant D and the Home Assistant +
  Whisper and Google TV alternatives are out of scope.
- **Docker is optional for stage 1.** The kickoff interview decides. Wake-on-LAN and LAN access
  from Docker Desktop may not work on every OS; the fallback is running the jar directly.
- **SmartThings is out of scope for v1.** At most it becomes a backup channel later, through a
  separate spec.
- **No agent and no Claude CLI on the TV itself.** Rechecked on 2026-12-20 that this is not
  feasible: Tizen apps are sandboxed web apps, retail TVs give the user no shell, and the remote's
  microphone is tied to Bixby.
- The list "Що треба протестувати на самому QN85C" (8 items, section 4) is the starting point for
  the E2 device spike. Items 5 and 8 (voice mode with custom connectors, tunnel compatibility) go
  to the E6 stage 2 spike.
- Tool names in plan step 4 (`tv_power`, `tv_launch`, …) are suggestions. The specs decide the
  final names.

---

# Claude керує Samsung QN85C через власний MCP-сервер

*Стан на 18 грудня 2026. Позначки: **(перевірено)** означає, що факт підтверджено офіційною документацією або вихідним кодом бібліотеки; **(спільнота)** означає звіти одного чи кількох користувачів; **(припущення)** означає висновок, який ніде прямо не підтверджено і який треба перевірити.*

## 1. Висновок

Запустити ШІ-агента всередині самого телевізора QN85C не вийде. Для Tizen немає застосунку Claude. Стороннє Tizen-застосування ізольоване від інших програм, а щоб встановити своє, потрібен сертифікат, прив'язаний до DUID конкретного ТВ. Мікрофон пульта фактично закріплений за Bixby. Робоча схема інша: «мозок» агента — офіційний застосунок Claude Pro на телефоні або ноутбуці з голосовим режимом (українська підтримується, але як бета), а телевізор стає пристроєм, яким Claude керує через локальний мережевий API Samsung за допомогою вашого MCP-сервера на ПК. Найкраще робити це у два етапи. **Етап 1:** сервер у Docker підключається як локальний MCP до Claude Desktop на ноутбуці, без виходу в інтернет і без сірих зон в умовах Anthropic. **Етап 2:** той самий сервер публікується через HTTPS-тунель як custom connector, і ним можна керувати голосом із телефона на дивані. Щомісячних витрат понад Pro немає: TMDB API безкоштовний для некомерційного використання, а тунель на безкоштовному тарифі — це припущення. Надійно працюватимуть увімкнення ТВ, запуск застосунків, відкриття сторінки в браузері ТВ, рекомендації, лог і пам'ять. Пошук «у якій підписці є фільм» надійний лише для Netflix. Для MEGOGO і Sweet.tv він тримається на вебпошуку та «сліпому» введенні тексту, а встановлення застосунків і виправлення налаштувань зводяться до макросів натискань без жодного зворотного зв'язку з екрана. Перш ніж будувати етап 2, перевірте одне: чи викликає голосовий режим мобільного Claude саме користувацькі (custom) конектори. Документація цього прямо не підтверджує.

## 2. Чотири архітектури: агент живе на телефоні чи ПК, але ніколи на ТВ

Порівнювати є що лише тому, що в Samsung є локальний WebSocket/REST API (порти 8001/8002). Через нього можна натискати клавіші, запускати застосунки за ID, відкривати URL у вбудованому браузері, вводити текст в екранну клавіатуру й перевіряти, чи запущений конкретний застосунок. Усе це реалізовано в бібліотеці samsungtvws, яку активно підтримують: версія 3.0.7 вийшла 2 листопада 2026 **(перевірено)** ([remote.py](https://raw.githubusercontent.com/xchwarze/samsung-tv-ws-api/master/samsungtvws/remote.py), [PyPI](https://pypi.org/project/samsungtvws/)). Варіанти нижче відрізняються лише тим, хто приймає голос і де працює Claude.

| | **A. Claude Desktop + локальний MCP** | **B. Телефон: голосовий режим Claude + custom connector** | **C. Claude Code (`claude -p`) + локальне розпізнавання мови** | **D. Без Claude: Bixby / SmartThings / Perplexity** |
|---|---|---|---|---|
| Де працює агент | Claude Desktop на ПК/ноутбуці (Windows) | Хмара Anthropic, інтерфейс у застосунку Claude на телефоні | CLI Claude Code на ПК, запуск зі скрипта | Сервіси Samsung на самому ТВ |
| Як керує ТВ | Локальний stdio MCP → WebSocket API ТВ у локальній мережі | Віддалений MCP на ПК, доступний через HTTPS:443 (тунель + OAuth) → WebSocket API у локальній мережі | Локальний MCP (власний або smartest-tv) → WebSocket API | Вбудоване керування |
| Як приймає голос | Голосовий режим Claude Desktop (uk, бета) | Голосовий режим на телефоні, hands-free (uk, бета); запасний шлях — диктування в текстовий чат | Мікрофон ПК → Whisper/Parakeet (uk, WER ≈ 6–7%) → скрипт → `claude -p` | Bixby з пульта або через SmartThings |
| Вартість/міс | 0 | 0 (тунель на безкоштовному тарифі — припущення) | 0 | 0 |
| Складність | Середня | Висока (OAuth, тунель, безпека) | Висока (STT, TTS, обв'язка) | Низька |
| Сценарії 1–5 | 1 частково, 2 так, 3 так, 4 слабко, 5 так | 1 частково, 2 так, 3 так, 4 слабко, 5 так | 1 частково, 2 так, 3 так, 4 слабко, 5 так (найгнучкіше: усе у файлах) | 3 частково, 2 без прив'язки до підписок; 1, 4, 5 ні |
| Головні обмеження | Голос працює лише біля ноутбука; не підтверджено, що голосовий режим бачить локальні MCP; ПК має бути увімкнений | Не підтверджено, що custom connectors працюють у голосовому режимі; керування ТВ виставлене в інтернет; ліміти Pro | Сіра зона умов Anthropic щодо автоматизованого доступу; голос лише біля ПК; токен `setup-token` не підтягує конектори claude.ai | Українська для Bixby не підтверджена; Vision AI Companion лише для моделей 2025+; підписок не бачить |

Варіант A найпростіший і найбезпечніший. Локальні MCP-сервери в Claude Desktop офіційно підтримуються на Windows, працюють у вашій мережі й нічого не відкривають назовні, але в claude.ai та мобільних чатах вони недоступні **(перевірено)** ([Help Center: local MCP](https://support.claude.com/en/articles/10949351-getting-started-with-local-mcp-servers-on-claude-desktop), [Help Center: custom connectors](https://support.claude.com/en/articles/11175166-getting-started-with-custom-connectors-using-remote-mcp)). Голосовий режим є в Claude Desktop, на вебі й на мобільних пристроях на всіх тарифах, але Anthropic прямо пише, що він «built to work best from your phone» **(перевірено)** ([Using voice mode](https://support.claude.com/en/articles/11101966-using-voice-mode)).

Варіант B — єдиний, що дає «говорю з дивана в телефон». Pro дозволяє додавати custom connectors через віддалений MCP. Мобільний Claude користується конекторами, налаштованими раніше на вебі чи в Desktop. За документацією, у голосовому режимі підключені інструменти працюють «the same way» як у текстовому чаті **(перевірено)** ([Connectors FAQ](https://claude.com/docs/connectors/faq), [Using voice mode](https://support.claude.com/en/articles/11101966-using-voice-mode)). Ціна цієї зручності в тому, що Anthropic звертається до вашого сервера зі своєї хмари. Сервер має бути публічно доступним на порту 443, а MCP-тунель до приватної мережі доступний лише на тарифі Enterprise **(перевірено)** ([Help Center](https://support.claude.com/en/articles/11175166-getting-started-with-custom-connectors-using-remote-mcp)). Готовий приклад такого підходу є: вбудований MCP Server у Home Assistant додається в Claude як custom connector з OAuth 2.0 + PKCE і теж вимагає доступу з інтернету **(перевірено)** ([Home Assistant MCP Server](https://www.home-assistant.io/integrations/mcp_server/)).

Варіант C технічно найгнучкіший, але юридично найслабший. Документація Claude Code дозволяє входити своєю підпискою в **немодифікований бінарник Claude Code**, а `claude setup-token` видає річний токен «for CI pipelines, scripts». Водночас Consumer Terms забороняють доступ «through automated or non-human means», якщо це прямо не дозволено. Ліміти Pro розраховані на «ordinary, individual usage» **(перевірено)** ([Legal and compliance](https://code.claude.com/docs/en/legal-and-compliance), [Authentication](https://code.claude.com/docs/en/authentication), [Consumer Terms](https://www.anthropic.com/legal/consumer-terms)). Демон, що цілодобово слухає мікрофон і на кожну фразу смикає `claude -p`, — це сіра зона. Локальне розпізнавання української саме по собі якісне: Whisper large-v3 дає 6,28% WER на FLEURS-uk, Parakeet tdt-0.6b-v3 — 6,84% **(перевірено)** ([Handy leaderboard](https://models.handy.computer/languages/uk)). Але без API цей текст однаково треба віддавати Claude Code.

Варіант D потрібен як точка відліку. Google Assistant зник із лінійки Samsung 2023 року ще до того, як 1 березня 2024 його прибрали зі старіших моделей **(перевірено)** ([Tom's Guide](https://www.tomsguide.com/tvs/say-goodbye-to-google-assistant-on-samsung-tvs)). Сторінки Samsung Україна згадують лише Bixby і не наводять списку мов. Vision AI Companion з Copilot і Perplexity офіційно заявлений лише для Q7F (2025) і новіших **(перевірено)** ([Samsung UA: голосове керування](https://www.samsung.com/ua/support/tv-audio-video/use-voice-controls-samsung-smart-tv/), [Samsung UA: Vision AI Companion](https://www.samsung.com/ua/support/tv-audio-video/what-is-vision-ai-companion-on-samsung-tvs/)). Samsung US обіцяв застосунок Perplexity для ТВ 2023–2024 років «with the latest OS upgrade» **(перевірено)** ([Samsung Newsroom](https://news.samsung.com/us/samsung-launches-first-ever-perplexity-ai-powered-tv-app-further-elevating-the-samsung-vision-ai-companion-experience/)). Проте навіть якщо він з'явиться, ваших підписок він не бачить і телевізором не керує **(припущення)**.

**Рекомендація: гібрид A → B з одним спільним MCP-сервером.** A дає робочий результат за вихідні без жодних ризиків. B додає телефон як мікрофон, коли A вже налагоджено. C варто тримати лише як інструмент розробки й налагодження (`claude mcp add`), а не як постійний голосовий демон.

## 3. Покроковий план: спершу ТВ, потім сервер, потім телефон

### Етап 0. Підготувати телевізор і зняти «паспорт» його API (1–2 години)

1. **Оновіть ПЗ і запишіть версію Tizen:** All Settings › Support › Software Update. Оновлення One UI Tizen (Tizen 9) масово надходило на ТВ 2023 року з кінця квітня 2026 **(перевірено)** ([Android Headlines](https://www.androidheadlines.com/2026/04/samsung-one-ui-tizen-tv-update-tizen-9-fix.html)). Версія важлива, бо на прошивках Tizen 9 помічали, що команда `DEEP_LINK` мовчки ігнорується **(спільнота)** ([smartest-tv driver](https://raw.githubusercontent.com/Hybirdss/smartest-tv/main/src/smartest_tv/_engine/drivers/samsung.py)). Заодно безкоштовно перевірте, чи з'явилися в магазині застосунків Perplexity або Copilot.
2. **Увімкніть Wake-on-LAN** (без нього ТВ не ввімкнути з мережі) і виставте Device Connection Manager › Access Notification Settings › **First Time Only**. Інакше новіші ТВ питатимуть дозвіл при кожному підключенні **(перевірено)** ([HA: Samsung Smart TV](https://www.home-assistant.io/integrations/samsungtv/), [samsungtvws README](https://github.com/xchwarze/samsung-tv-ws-api)). Закріпіть за ТВ і ПК статичні IP у роутері. Вони мають бути в **одній підмережі**, бо між підмережами чи VLAN WebSocket-з'єднання відхиляються **(перевірено)** (там само).
3. **Зніміть паспорт API з ПК:** `pip install "samsungtvws[async,encrypted,cli]"` (Python ≥ 3.10), далі `samsungtv --host <ip> apps`. Мета — отримати ID MEGOGO і Sweet.tv: у публічних списках їх немає, є лише Netflix `3201907018807`, YouTube `111299001912` і браузер `org.tizen.browser` **(перевірено)** ([samsungtvws README](https://github.com/xchwarze/samsung-tv-ws-api), [rs.ltd app list](https://rs.ltd/apps/remote-control-tv/custom-apps/samsung/)). На новіших ТВ список застосунків часто не віддається **(спільнота)** ([HA community](https://community.home-assistant.io/t/samsung-smart-tv-and-samsungtv-smart-integrations/777001)). Запасний шлях — Developer Mode і `sdb shell 0 applist` ([tk-doc](https://tk-doc.pages.dev/docs/Misc/ha-samsung-tizen)). Тут же вручну перевірте відкриття URL у браузері ТВ, `send_text` в екранну клавіатуру всередині MEGOGO і Sweet.tv, а також запуск Netflix і YouTube через DIAL.

### Етап 1. Власний MCP-сервер у Docker на ПК (вихідні)

4. **Ядро керування ТВ.** Найшвидший шлях — тонкий Python-сервер поверх samsungtvws. Якщо хочеться Java, протокол простий: JSON поверх WSS:8002. Клавіші йдуть у канал `ms.remote.control`, запуск — подією `ed.apps.launch` з `DEEP_LINK`/`NATIVE_LAUNCH` і `metaTag`, текст — через `SendInputString` у base64 **(перевірено)** ([remote.py](https://raw.githubusercontent.com/xchwarze/samsung-tv-ws-api/master/samsungtvws/remote.py)). Мінімальний набір інструментів:
    - `tv_power` (WoL або `KEY_POWER`);
    - `tv_keys` (послідовність клавіш);
    - `tv_launch(alias)` з таблицею псевдонімів netflix/megogo/sweettv/youtube/browser;
    - `tv_app_status`;
    - `tv_open_url`;
    - `tv_type`;
    - `play_netflix(id)` і `play_youtube(id)`.

   Для запуску зробіть «драбину» з перевіркою, як у smartest-tv: DIAL (для Netflix тіло `m=https://www.netflix.com/watch/{id}&source_type=4`) → `DEEP_LINK` → `POST applications/{id}` → `NATIVE_LAUNCH`, і після кожного кроку `GET applications/{id}` **(перевірено в коді; на QN85C не тестувалося)** ([dial.py](https://raw.githubusercontent.com/Hybirdss/smartest-tv/main/src/smartest_tv/_engine/dial.py), [samsung driver](https://raw.githubusercontent.com/Hybirdss/smartest-tv/main/src/smartest_tv/_engine/drivers/samsung.py)). Готовий smartest-tv (`pip install "stv[samsung]"`, 21 MCP-інструмент) підійде як референс або для швидкого старту, але автор сам пише, що драйвер Samsung «need real-world testing» ([README](https://raw.githubusercontent.com/Hybirdss/smartest-tv/main/README.md)).
5. **Каталог і доступність.** Інструмент `catalog_find(title)` шукає через TMDB (`language=uk-UA`) і викликає `/movie/{id}/watch/providers`, з якого бере регіон UA. Найперше один раз викличте `/watch/providers/movie?watch_region=UA` і з'ясуйте, чи взагалі є MEGOGO і Sweet.tv серед провайдерів. Дані TMDB про провайдерів надходять від JustWatch, потребують атрибуції JustWatch і не містять deep links **(перевірено)** ([TMDB docs](https://developer.themoviedb.org/reference/movie-watch-providers), [TMDB FAQ](https://developer.themoviedb.org/docs/faq)). Для MEGOGO і Sweet.tv розраховуйте на вбудований вебпошук Claude (`site:megogo.net`, `site:sweet.tv`), а не на скрейпінг. Їхні сторінки пошуку закриті в robots.txt, публічних API немає **(перевірено 18.12.2026)**.
6. **Пам'ять і лог на боці сервера, а не лише в Claude.** Додайте middleware, що пише кожен виклик інструмента в JSONL або Postgres, а також інструменти `get_profile`, `save_preference` і `log_feedback` («сподобалось / ні»). Чому так: пам'ять і чати Claude працюють на Pro, але документація голосового режиму пам'ять не згадує ([Help Center: memory](https://support.claude.com/en/articles/11817273)). Серверний профіль однаково доступний із Desktop, телефона й Claude Code. Початкові вподобання імпортуйте з експорту історії: Netflix дає CSV через Account › Profiles › Viewing activity › Download all ([Netflix Help](https://help.netflix.com/en/node/101917)), YouTube — `watch-history.json` через Google Takeout. YouTube Data API історію переглядів не віддає з 2016 року ([TakeoutDay](https://takeoutday.org/guides/how-to-export-youtube-data)). Для MEGOGO і Sweet.tv способу експорту не знайдено, тож там єдиним джерелом буде ваш лог і оцінки.
7. **Скіли — у трьох шарах.**
    - **Проєкт «ТВ-асистент» у claude.ai.** В інструкції: список підписок, «українська озвучка → спершу MEGOGO/Sweet.tv», «перед запуском завжди перевіряй доступність». Проєкт має власну пам'ять ([Help Center: memory](https://support.claude.com/en/articles/11817273)).
    - **Власний Skill (SKILL.md)** зі сценаріями «знайди й увімкни», «порекомендуй», «встанови застосунок» і послідовностями клавіш. Завантаження власних скілів на Pro працює лише з увімкненим «Code execution and file creation» **(перевірено)** ([Use skills in Claude](https://support.claude.com/en/articles/12512180-use-skills-in-claude)).
    - **MCP Prompts на самому сервері** — переносяться між клієнтами разом із сервером.
8. **Підключення до Claude Desktop.** Пропишіть сервер у `claude_desktop_config.json` як stdio-процес, наприклад `docker run -i …`. Для налагодження використовуйте `claude mcp add` у Claude Code. Перевірте голосом із ноутбука: «Увімкни телевізор і відкрий Netflix», «Де подивитися "Дюну"?».

### Етап 2. Телефон як мікрофон на дивані

9. **HTTP-транспорт і OAuth.** Додайте серверу HTTP-транспорт MCP і OAuth 2.0. Як зразок візьміть схему Home Assistant: OAuth + PKCE з «Claude's published identity» без client secret **(перевірено)** ([HA MCP Server](https://www.home-assistant.io/integrations/mcp_server/)). Опублікуйте на 443 через Cloudflare Tunnel або Tailscale Funnel. Сумісність цих тунелів із хмарними конекторами Claude не перевірено **(припущення)**. Назовні виставляйте лише MCP-ендпоінт: порти ТВ 8001/8002 у жодному разі не відкривайте.
10. **Додавання конектора.** На вебі: claude.ai › Plugins › Add › Add custom connector. Додати новий конектор із телефона не можна, але після додавання він з'явиться й на телефоні **(перевірено)** ([Changelog: Plugins page](https://claude.com/changelog/plugins-page-on-enterprise-plans), [Connectors FAQ](https://claude.com/docs/connectors/faq)). На телефоні відкрийте чат у проєкті «ТВ-асистент», увімкніть голосовий режим і перевірте, чи справді відбувається виклик інструмента: подивіться серверний лог.
11. **Запасний шлях.** Якщо голосовий режим не викликає custom connector, використовуйте диктування в текстовий чат на телефоні: конектор той самий, різниця лише в тому, що відповідь доведеться читати ([Help Center: dictation](https://support.claude.com/en/articles/10065434-using-dictation-on-claude-mobile)).

### Як закриваються п'ять сценаріїв

| Сценарій | Реалізація | Надійність |
|---|---|---|
| 1. У якій підписці фільм і відкрити | TMDB + JustWatch (UA) для Netflix; вебпошук для MEGOGO/Sweet.tv/YouTube; запуск через DIAL (Netflix, YouTube) або застосунок + пошук із `tv_type` (MEGOGO, Sweet.tv) | Netflix висока; MEGOGO/Sweet.tv середня — формат deep link не задокументований, введення тексту в їхніх клавіатурах не перевірене |
| 2. Рекомендації лише з доступного | Схожі й рекомендовані через TMDB, фільтр за перевіреною доступністю, ваш профіль і лог | Висока для Netflix, середня для решти; коштує ліміту Pro через вебпошук |
| 3. Пошук у браузері ТВ | `open_browser(url)` = запуск `org.tizen.browser` з URL — працює **(спільнота)** ([axgkl](https://axgkl.github.io/blog/ll/devices/tv_q8)) | Висока; чи відтворюватиме браузер ТВ відео сервісів з DRM — **припущення, швидше ні** |
| 4. Встановити застосунок / розв'язати проблему | Немає API: макрос «Apps → пошук → Install» наосліп; `PUT applications/{id}` існує в бібліотеці, але не підтверджений на ТВ 2023 року ([rest.py](https://raw.githubusercontent.com/xchwarze/samsung-tv-ws-api/master/samsungtvws/rest.py)) | Низька. Найближча робоча заміна: фото екрана з телефона в чат Claude і покрокові підказки, кнопки натискаєте ви або агент |
| 5. Лог, вподобання, скіли | Серверний JSONL/БД, профіль, Project, Skill, MCP Prompts; історія чатів як додатковий лог (голосові розмови зберігаються як транскрипт) ([Using voice mode](https://support.claude.com/en/articles/11101966-using-voice-mode)) | Висока |

## 4. Ризики й відкриті питання: межі ставлять умови Anthropic і API Samsung, які не бачить екрана

**Умови Anthropic.** Використовувати **Agent SDK з підпискою заборонено**. За документацією, розробники на Agent SDK мають автентифікуватися через API key, а в лютому 2026 Anthropic уточнила, що OAuth-токени підписки в будь-якому іншому продукті, «including the Agent SDK», використовувати не дозволено **(перевірено / преса)** ([Agent SDK overview](https://code.claude.com/docs/en/agent-sdk/overview), [The Register](https://www.theregister.com/2026/02/20/anthropic_clarifies_ban_third_party_claude_access)). З 5 квітня 2026 підписки не покривають сторонні харнеси на кшталт OpenClaw ([The Decoder](https://the-decoder.com/anthropic-cuts-off-third-party-tools-like-openclaw-for-claude-subscribers-citing-unsustainable-demand/)). **`claude -p` / Claude Code — сіра зона.** Немодифікований бінарник із власною підпискою дозволений, але цілодобовий голосовий демон може не вкластися в «ordinary, individual usage», а Anthropic залишає за собою право вживати заходів «without prior notice» ([Legal and compliance](https://code.claude.com/docs/en/legal-and-compliance)). **Custom connectors потребують публічного HTTPS на 443.** Приватний тунель доступний лише на Enterprise. Dispatch, тобто керування комп'ютером із телефона, закрили 11 грудня 2026, тож розраховувати на нього як на міст не можна ([Dispatch retired](https://support.claude.com/en/articles/13947068)). Нарешті, чати, голос, Claude Code і Desktop витрачають **спільний пул лімітів Pro** (5-годинне вікно плюс тижневий ліміт, конкретних чисел немає). Якщо ліміт вичерпано, агент недоступний до скидання, а докупити використання бюджет не дозволяє ([Usage limits](https://support.claude.com/en/articles/11647753-understanding-usage-and-length-limits)). Тому прості команди на кшталт гучності чи паузи краще лишити фізичному пульту.

**Технічні обмеження Samsung.** API **не повертає ні знімка екрана, ні тексту інтерфейсу, ні рівня гучності, ні застосунку на передньому плані**. Гучність змінюється лише по кроку через `KEY_VOLUP`/`KEY_VOLDOWN` **(перевірено)** ([smartest-tv driver](https://raw.githubusercontent.com/Hybirdss/smartest-tv/main/src/smartest_tv/_engine/drivers/samsung.py)). Отже, будь-яка багатокрокова навігація відбувається наосліп. SmartThings годиться лише як резервний канал. Персональні токени (PAT), створені після 30 грудня 2024, живуть 24 години, а довготривалі токени планують зробити функцією **платного** Developer Plan **(перевірено)** ([SmartThings Community, 14.12.2026](https://community.smartthings.com/t/update-on-long-lived-personal-access-tokens-pats-expiration-delayed-new-features-coming/314618)). До того ж атрибут поточного застосунку з серпня 2026 зламаний щонайменше на одній моделі 2023 року **(спільнота)** ([SmartThings Community](https://community.smartthings.com/t/title-samsung-tv-tvchannelname-stopped-reporting-the-currently-running-app/311123)). Встановити власний .wgt на ТВ 2023 року технічно можна через Developer Mode і Tizen Studio, але це вимагає сертифіката під DUID, а встановлення з USB більше не підтримується ([Samsung Developers](https://developer.samsung.com/smarttv/develop/getting-started/using-sdk/tv-device.html), [forum](https://forum.developer.samsung.com/t/wgt-distribution-tizen-7-cert-problem/29153)).

**Безпека.** Публікуючи сервер в інтернет, ви даєте зовнішній доступ до керування телевізором. Обов'язкові OAuth, мінімальний набір інструментів (за зразком HA, де `/api/mcp/assist` відкриває лише «Device control»), обмеження частоти запитів і лог. Claude in Chrome (є на Pro) уміє переглядати вебкаталоги сервісів на ПК, але сама Anthropic називає його «still risky» і за замовчуванням вмикає автоматичне схвалення дій ([Claude in Chrome](https://support.claude.com/en/articles/12012173-getting-started-with-claude-in-chrome)). Тримайте його вимкненим для цього сценарію.

**Що треба протестувати на самому QN85C до написання коду:**

1. Чи віддає ТВ список застосунків (`samsungtv apps`) і які ID мають MEGOGO та Sweet.tv.
2. Чи спрацьовують DIAL для Netflix і YouTube та `DEEP_LINK` після оновлення до Tizen 9.
3. Чи вводить `send_text` текст у клавіатури всередині MEGOGO і Sweet.tv.
4. Чи вмикається ТВ через WoL із режиму очікування.
5. Чи викликає голосовий режим (Desktop і мобільний) локальний та custom MCP.
6. Наскільки голосовий режим розпізнає українську: це бета, даних про точність немає.
7. Чи є MEGOGO і Sweet.tv серед UA-провайдерів у TMDB.
8. Чи пропускає обраний тунель запити хмарного конектора Claude.

**Найближчі альтернативи там, де план не працює.** Якщо custom connector не працює в голосовому режимі на телефоні, лишається диктування в чат або варіант A на ноутбуці біля дивана. Якщо треба «бачити» екран, найпростіше сфотографувати його телефоном і надіслати фото в чат Claude. Повністю голосовий сценарій без обмежень Claude дає Home Assistant із локальним Whisper і безкоштовною або локальною LLM, але це вже не Claude ([HA: AI/voice integrations](https://www.home-assistant.io/integrations/category/ai_voice/)). Приставка Google TV з Gemini — це додаткові витрати, і Україна не входить у список країн для Gemini на Google TV ([Google TV Help](https://support.google.com/googletv/answer/16522213)). Сам Claude доступний в Україні, крім окупованих регіонів, тож Чернівецька область під обмеження не потрапляє ([Supported countries](https://www.anthropic.com/supported-countries)).

## 5. Джерела

**Anthropic / Claude**
- Custom connectors using remote MCP — https://support.claude.com/en/articles/11175166-getting-started-with-custom-connectors-using-remote-mcp
- Connectors FAQ — https://claude.com/docs/connectors/faq
- Plugins page changelog — https://claude.com/changelog/plugins-page-on-enterprise-plans
- Local MCP servers on Claude Desktop — https://support.claude.com/en/articles/10949351-getting-started-with-local-mcp-servers-on-claude-desktop
- Using voice mode — https://support.claude.com/en/articles/11101966-using-voice-mode
- Dictation on Claude mobile — https://support.claude.com/en/articles/10065434-using-dictation-on-claude-mobile
- Memory — https://support.claude.com/en/articles/11817273
- Use skills in Claude — https://support.claude.com/en/articles/12512180-use-skills-in-claude
- Usage and length limits — https://support.claude.com/en/articles/11647753-understanding-usage-and-length-limits
- Claude Code with Pro/Max — https://support.claude.com/en/articles/11145838-using-claude-code-with-your-pro-or-max-plan
- Claude Code: Legal and compliance — https://code.claude.com/docs/en/legal-and-compliance
- Claude Code: Authentication — https://code.claude.com/docs/en/authentication
- Agent SDK overview — https://code.claude.com/docs/en/agent-sdk/overview
- Consumer Terms — https://www.anthropic.com/legal/consumer-terms
- Dispatch retired — https://support.claude.com/en/articles/13947068
- Claude in Chrome — https://support.claude.com/en/articles/12012173-getting-started-with-claude-in-chrome
- Supported countries — https://www.anthropic.com/supported-countries
- The Register, 20.02.2026 — https://www.theregister.com/2026/02/20/anthropic_clarifies_ban_third_party_claude_access
- The Decoder, 04.04.2026 — https://the-decoder.com/anthropic-cuts-off-third-party-tools-like-openclaw-for-claude-subscribers-citing-unsustainable-demand/

**Керування Samsung TV**
- samsungtvws (GitHub) — https://github.com/xchwarze/samsung-tv-ws-api
- samsungtvws remote.py — https://raw.githubusercontent.com/xchwarze/samsung-tv-ws-api/master/samsungtvws/remote.py
- samsungtvws rest.py — https://raw.githubusercontent.com/xchwarze/samsung-tv-ws-api/master/samsungtvws/rest.py
- samsungtvws на PyPI — https://pypi.org/project/samsungtvws/
- smartest-tv README — https://raw.githubusercontent.com/Hybirdss/smartest-tv/main/README.md
- smartest-tv Samsung driver — https://raw.githubusercontent.com/Hybirdss/smartest-tv/main/src/smartest_tv/_engine/drivers/samsung.py
- smartest-tv dial.py — https://raw.githubusercontent.com/Hybirdss/smartest-tv/main/src/smartest_tv/_engine/dial.py
- Home Assistant: Samsung Smart TV — https://www.home-assistant.io/integrations/samsungtv/
- Home Assistant: MCP Server — https://www.home-assistant.io/integrations/mcp_server/
- Home Assistant: AI/voice integrations — https://www.home-assistant.io/integrations/category/ai_voice/
- HA community: app list on Samsung — https://community.home-assistant.io/t/samsung-smart-tv-and-samsungtv-smart-integrations/777001
- rs.ltd Samsung app IDs — https://rs.ltd/apps/remote-control-tv/custom-apps/samsung/
- tk-doc HA Samsung Tizen — https://tk-doc.pages.dev/docs/Misc/ha-samsung-tizen
- axgkl blog (TV Q8, browser launch) — https://axgkl.github.io/blog/ll/devices/tv_q8
- SmartThings: PAT update 14.12.2026 — https://community.smartthings.com/t/update-on-long-lived-personal-access-tokens-pats-expiration-delayed-new-features-coming/314618
- SmartThings: tvChannelName bug — https://community.smartthings.com/t/title-samsung-tv-tvchannelname-stopped-reporting-the-currently-running-app/311123
- Samsung Developers: TV device / Developer Mode — https://developer.samsung.com/smarttv/develop/getting-started/using-sdk/tv-device.html
- Samsung forum: Tizen 7 cert problem — https://forum.developer.samsung.com/t/wgt-distribution-tizen-7-cert-problem/29153

**Контент і дані**
- TMDB: movie watch providers — https://developer.themoviedb.org/reference/movie-watch-providers
- TMDB FAQ (умови) — https://developer.themoviedb.org/docs/faq
- JustWatch Україна — https://www.justwatch.com/ua
- Netflix: завантаження історії переглядів — https://help.netflix.com/en/node/101917
- YouTube Takeout guide — https://takeoutday.org/guides/how-to-export-youtube-data

**Голос і екосистема Samsung/Google**
- Handy ASR leaderboard (uk) — https://models.handy.computer/languages/uk
- Samsung UA: голосове керування — https://www.samsung.com/ua/support/tv-audio-video/use-voice-controls-samsung-smart-tv/
- Samsung UA: Vision AI Companion — https://www.samsung.com/ua/support/tv-audio-video/what-is-vision-ai-companion-on-samsung-tvs/
- Samsung Newsroom: Perplexity TV app — https://news.samsung.com/us/samsung-launches-first-ever-perplexity-ai-powered-tv-app-further-elevating-the-samsung-vision-ai-companion-experience/
- Android Headlines: One UI Tizen на ТВ 2023 — https://www.androidheadlines.com/2026/04/samsung-one-ui-tizen-tv-update-tizen-9-fix.html
- Tom's Guide: Google Assistant зник із Samsung TV — https://www.tomsguide.com/tvs/say-goodbye-to-google-assistant-on-samsung-tvs
- Google TV Help: Gemini on Google TV — https://support.google.com/googletv/answer/16522213