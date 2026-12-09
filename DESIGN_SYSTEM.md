# NewCatroid Design System & Architecture Guide (M3 Expressive Dark)

> **Назначение документа:** Единый технический стандарт и системный промпт-спецификация для разработки и редизайна экранов, диалогов и виджетов в **NewCatroid** (`Danvex`). Любой новый код или перенос существующего экрана **обязан** строго следовать правилам этого файла.

---

## 1. Технический стек и критические ограничения библиотек

При генерации XML-разметки и Kotlin/Java-кода **запрещено** использовать API из новых версий Material 3 (1.5+ / 1.10+), так как проект собран на стабильной ветке Material 1.2.1.

### 1.1. Версии и зависимости проекта
* **Языки:** Kotlin + Java (смешанная кодовая база, все публичные API дизайн-системы должны иметь `@JvmStatic` / `@JvmOverloads` для совместимости с Java-фрагментами).
* **Material Components:** `com.google.android.material:material:1.2.1`
* **Динамическая физика / Пружины:** `androidx.dynamicanimation:dynamicanimation:1.0.0` (`SpringAnimation`, `SpringForce`, `FloatValueHolder`).
* **Переходы (Transitions):** `androidx.transition:transition` (`TransitionManager`, `TransitionSet`, `Slide`, `Fade`).
* **Базовая тема приложения:** `Catroid` (наследник `Theme.MaterialComponents.NoActionBar.Bridge`).

### 1.2. Запрещённые API (вызовут ошибку компиляции или краш в рантайме)
1. **НЕ ИСПОЛЬЗОВАТЬ** `MaterialSwitch` → использовать только **`org.catrobat.catroid.ui.design.NcSwitch`** (или `SwitchMaterial` в редких системных местах).
2. **НЕ ИСПОЛЬЗОВАТЬ** `MaterialDivider` → использовать обычный `<View android:layout_height="1dp" android:background="@color/nc_divider" />` либо разделение карточек через `MotionKit.applyExpressiveGroup(...)` с зазором `@dimen/nc_group_gap` (`3dp`).
3. **НЕ ИСПОЛЬЗОВАТЬ** атрибуты `app:shapeAppearanceOverlay` с `M3` токенами (`ShapeAppearance.Material3.*`) и `TextAppearance.Material3.*` — в проекте определены собственные стили `Widget.NewCatroid.*` и `TextAppearance.NewCatroid.*`.
4. **НЕ ИСПОЛЬЗОВАТЬ** `LinearProgressIndicator` с `app:waveAmplitude` из Material 1.13+ — для M3 Expressive волнистых индикаторов в проекте написан собственный движок **`NcM3ProgressRenderer`** и **`NcWavyProgressBar`**.
5. **НЕ ИСПОЛЬЗОВАТЬ** `Toast.makeText(...)` и `Snackbar.make(...)` для пользовательских уведомлений и фоновых операций — вместо них используется **`DynamicIslandManager`**.

### 1.3. Обязательные правила для `TextInputLayout` (защита от жёлтого Hover на мышке/планшете)
В Material 1.2.1 `FilledBox` при наведении курсора мыши (`state_hovered="true"`) подмешивает системный жёлто-зелёный highlight из `Bridge`-темы.
* **Всегда** использовать стиль `style="@style/Widget.NewCatroid.Input"` (верхние углы `4dp`) или `style="@style/Widget.NewCatroid.Input.Physics"` (верхние углы `12dp`, нижние `0dp` с нижней линией).
* Внутрь `TextInputEditText` **всегда** добавлять:
  ```xml
  android:defaultFocusHighlightEnabled="false"
  android:textColor="@color/nc_text_primary"
  ```
* В ресурсах уже переопределены `res/color/mtrl_filled_background_color.xml`, `res/color/nc_input_stroke.xml` и атрибуты `colorControlHighlight` в `styles.xml` — не удалять их и не задавать `app:boxBackgroundColor` хардкодом в XML.

---

## 2. Цветовая палитра (Dark-First M3 Expressive)

Все цвета определены в `res/values/nc_colors.xml`. Запрещено использовать хардкод `#FFFFFF`, `#000000` или случайные hex-цвета в XML.

| Токен ресурса | Hex | Назначение |
| :--- | :--- | :--- |
| `@color/nc_bg` | `#0B111E` | Основной фон экранов (глубокий ночной сине-графитовый) |
| `@color/nc_surface` | `#121B2E` | Фон карточек, групп настроек, диалогов и BottomSheet |
| `@color/nc_surface_elevated` | `#19253E` | Приподнятые элементы, активные строки в списках, состояние `hovered` |
| `@color/nc_surface_field` | `#162238` | Фон текстовых полей (`TextInputLayout`) |
| `@color/nc_island_bg` | `#0F1729` | Фон капсулы и карточек `DynamicIslandView` |
| `@color/nc_accent` | `#7CC4FF` | Основной акцент (кнопки, активные тумблеры, фокус, прогресс) |
| `@color/nc_accent_container` | `#1E3A5F` | Тональный контейнер (Tonal кнопки, бейджи процентов, hover-подсветка) |
| `@color/nc_on_accent` | `#06203A` | Текст и иконки поверх заливки `@color/nc_accent` |
| `@color/nc_text_primary` | `#EEF4FF` | Основной текст заголовков и значений |
| `@color/nc_text_secondary` | `#96A8C8` | Вторичный текст, подписи, подсказки, иконки шевронов |
| `@color/nc_outline` | `#263552` | Контур карточек и обводка `OutlinedButton` |
| `@color/nc_outline_field` | `#33476B` | Нижняя линия текстовых полей в покое |
| `@color/nc_success` | `#7AD9A2` | Успешное завершение, валидный статус |
| `@color/nc_warning` | `#FFD166` | Предупреждения |
| `@color/nc_danger` | `#FF8A95` | Ошибки, деструктивные действия (удаление, отмена) |
| `@color/nc_danger_container` | `#4A1C24` | Фон кнопок удаления и индикации отмены |

### Акцентные цвета для тематических задач в Dynamic Island
Для разделения разных типов фоновых процессов допускается передавать кастомный `accentColor` в `IslandTask`:
* Системные / скачивание / APK: `0xFF7CC4FF.toInt()` (`@color/nc_accent`)
* Kove AI / нейросети / 3D-импорт: `0xFFB69DF8.toInt()` (мягкий лавандовый)
* Компиляция / шейдеры / успешная сборка: `0xFF7AD9A2.toInt()` (`@color/nc_success`)

---

## 3. Типографика, отступы и радиусы (`nc_dimens.xml` & `nc_design_system.xml`)

### 3.1. Шкала отступов и радиусов
* `@dimen/nc_space_xs` = `4dp`
* `@dimen/nc_space_s` = `8dp`
* `@dimen/nc_space_m` = `12dp`
* `@dimen/nc_space_l` = `16dp`
* `@dimen/nc_space_xl` = `24dp`
* `@dimen/nc_group_gap` = `3dp` (зазор между плитками внутри одной смысловой группы)
* `@dimen/nc_radius_group_outer` = `20dp` (внешние углы первой и последней плитки в группе)
* `@dimen/nc_radius_group_inner` = `6dp` (внутренние смежные углы плиток внутри группы)
* `@dimen/nc_radius_pill` = `100dp` (капсулы кнопок, бейджей и компактного острова)
* `@dimen/nc_content_max_width` = `640dp` (ограничение ширины контента на планшетах и в альбомной ориентации)

### 3.2. Готовые стили виджетов (`Widget.NewCatroid.*`)
* **Кнопки:**
  * `Widget.NewCatroid.Button.Filled` — главная CTA-кнопка (капсула, заливка `nc_accent`, текст `nc_on_accent`).
  * `Widget.NewCatroid.Button.Tonal` — второстепенное действие (заливка `nc_accent_container`, текст `nc_accent`).
  * `Widget.NewCatroid.Button.Outlined` — нейтральное действие с контуром `nc_outline`.
  * `Widget.NewCatroid.Button.Danger` — удаление / сброс (заливка `nc_danger_container`, текст `nc_danger`).
* **Текстовые стили:**
  * `TextAppearance.NewCatroid.Headline` — `20sp`, Bold, `nc_text_primary`.
  * `TextAppearance.NewCatroid.Title` — `16sp`, Bold, `nc_text_primary`.
  * `TextAppearance.NewCatroid.SectionHeader` — `12sp`, Bold, AllCaps, `letterSpacing="0.06"`, `nc_accent` (используется над группами настроек).
  * `TextAppearance.NewCatroid.Body` — `14sp`, `nc_text_primary`.
  * `TextAppearance.NewCatroid.Caption` — `12sp`, `nc_text_secondary`.

---

## 4. Архитектура экранов и паттерн M3 Expressive Groups

### 4.1. Принцип смысловых групп (Segmented Cards)
Вместо длинных однородных списков с разделителями элементы объединяются в **смысловые группы** (по 2–5 пунктов):
1. Контейнер группы — `LinearLayout` (`orientation="vertical"`).
2. Между дочерними элементами группы ставится `android:layout_marginBottom="@dimen/nc_group_gap"` (`3dp`), у последнего элемента отступ не ставится.
3. Пункты, открывающие новый экран или модальный диалог, **обязаны** иметь стрелку перехода справа:
   ```xml
   android:drawableEnd="@drawable/ic_nc_chevron_right"
   android:drawablePadding="12dp"
   ```
   Мгновенные действия (очистить, переключить, обновить) **не имеют** стрелки справа.
4. В коде (`onViewCreated` / `onCreate`) для каждого контейнера группы вызывается:
   ```kotlin
   MotionKit.applyExpressiveGroup(binding.groupContainer)
   ```
   Этот метод автоматически:
   * Скругляет внешние углы группы в `20dp`, а внутренние в `6dp` (если в группе виден только 1 элемент — делает все 4 угла `20dp`, корректно учитывая `View.GONE`).
   * Вешает фоновый `GradientDrawable` (`@color/nc_surface`) с мягким ripple-эффектом.
   * Подключает тактильный пружинный отклик (`applySpringTouch`) и вибро-отклик (`hapticTick`).

### 4.2. Адаптивность (Телефон vs Планшет)
* Корневой скролл-контейнер на экранах настроек и форм **должен** центрировать контент и ограничивать максимальную ширину через `@dimen/nc_content_max_width` (`640dp`):
  ```xml
  app:layout_constraintStart_toStartOf="parent"
  app:layout_constraintEnd_toEndOf="parent"
  app:layout_constraintWidth_max="@dimen/nc_content_max_width"
  ```
* Чтобы нижний `DynamicIslandView` не перекрывал последний элемент на экране, у `ScrollView` или `RecyclerView` **обязательно** задавать:
  ```xml
  android:clipToPadding="false"
  android:paddingBottom="112dp"
  ```

### 4.3. Кастомные компоненты проекта (`org.catrobat.catroid.ui.design`)
* **`NcSwitch`** — кастомный тумблер в стиле Material 3 Expressive:
  * Трек `52dp × 32dp` с плавной интерполяцией цвета и обводки.
  * Ползунок (`thumb`) меняет диаметр от `16dp` (выкл) до `24dp` (вкл), расширяется до `28dp` при нажатии и рисует галочку `✓` / крестик `×` внутри.
  * Имеет встроенную пружинную физику (`SpringAnimation`) и тактильный отклик.
* **`NcM3ProgressRenderer`** — статический рендерер на `Canvas`:
  * `drawMorphingLoader(...)` — 7-фигурный морфинг-лоадер M3 (круг → скруглённый квадрат → клевер → 8-лучевая звезда → пятиугольник → капсула → щит) с непрерывным вращением.
  * `drawLinearWavyProgress(...)` — линейный волнистый прогресс-бар (поддерживает как `0..100%` с бегущей волной и точкой на конце, так и бесконечный режим `-1f`).
  * `drawCircularWavyProgress(...)` — круговой волнистый прогресс-бар для свёрнутого состояния острова (`DOCKED_ORB`).
* **`NcWavyProgressBar`** — готовая `View`-обёртка над `NcM3ProgressRenderer` для использования в обычных XML-разметках и диалогах.

---

## 5. Система анимаций (`MotionKit`)

В проекте **запрещено** делать резкие смены видимости (`View.VISIBLE` / `View.GONE` без анимации при пользовательских действиях) и линейные интерполяторы для UI-элементов.

### 5.1. Эталонные кривые M3 Expressive
* **Появление / Раскрытие (`Emphasized Decelerate`):** `PathInterpolator(0.05f, 0.7f, 0.1f, 1.0f)`, длительность `220–280 мс`.
* **Уход / Сворачивание (`Emphasized Accelerate`):** `PathInterpolator(0.3f, 0.0f, 0.8f, 0.15f)`, длительность `120–190 мс`.
* **Физические пружины (`SpringAnimation`):**
  * Кнопки и карточки при нажатии: `stiffness = 500f`, `dampingRatio = 0.72f`, масштаб `0.95f..0.97f`.
  * Раскрытие / морфинг контейнеров: `stiffness = 380f`, `dampingRatio = 0.74f`.
  * Выпрыгивающие бейджи / счётчики: `stiffness = 460f`, `dampingRatio = 0.56f` (лёгкий отскок).

### 5.2. Методы `MotionKit`
* `view.applySpringTouch(pressedScale = 0.96f)` — добавляет пружинное сжатие при `ACTION_DOWN` и возврат при `ACTION_UP` / `ACTION_CANCEL` (не ломает `OnClickListener` и корректно работает внутри `ScrollView`).
* `MotionKit.animateScale(view, targetScale, stiffness, dampingRatio)` — запускает или перенаправляет активную пружину масштаба.
* `MotionKit.hapticTick(view)` — лёгкий системный щелчок (`CLOCK_TICK`).
* `MotionKit.hapticThreshold(view)` — акцентированный вибро-отклик при пересечении порога жеста (`LONG_PRESS`).

### 5.3. Переходы между шагами и экранами (Shared-Axis)
При переключении шагов в визардах (как в диалоге сборщика APK) или переходе *Список → Детали* используйте направленный сдвиг по оси X:
* Вперёд (`next`): старый контент уходит влево (`-38dp`, `alpha -> 0`, `130–150 мс`), новый выезжает справа (`+38dp -> 0`, `alpha -> 1`, `240–260 мс`).
* Назад (`back`): зеркально в обратную сторону.

---

## 6. Dynamic Island v4 (`DynamicIslandManager` и `DynamicIslandView`)

Динамический остров — глобальный оверлей уровня `Activity` (встроен в `BaseActivity`), который переживает переходы между экранами, повороты экрана и отображает как короткие уведомления (тосты), так и долгие параллельные фоновые задачи.

### 6.1. Жизненный цикл и режимы отображения (`IslandMode`)
1. `HIDDEN` — скрыт (нет ни задач, ни тостов).
2. `COMPACT_PILL` — компактная пилюля внизу экрана (показывает тост или сводку активных задач + общий процент). Через `3.5 сек` бездействия автоматически сворачивается в `DOCKED_ORB`.
3. `DOCKED_ORB` — плавающий кружок `52dp × 52dp` в одном из 4 углов экрана (`DockCorner`). При `2+` задачах поверх угла парит кружок-счётчик. Можно перетащить в любой угол или в нижнюю центральную зону для возврата в пилюлю.
4. `EXPANDED_SINGLE` — детальная карточка одной задачи (прогресс, мета-чипы, футер, кнопки действий, кастомный слот). Сворачивается тапом по шапке, тапом мимо карточки или свайпом шапки.
5. `EXPANDED_MULTI` — список всех активных задач (`2+`).
   * **Тап по строке** → плавный переход *Master → Detail* (`EXPANDED_SINGLE`) с кнопкой `←` для возврата к списку.
   * **Свайп строки вбок** → отмена конкретной задачи с плавным схлопыванием строки по высоте без закрытия списка.
6. `CONFIRM_CANCEL` — встроенное подтверждение отмены при быстром свайпе единственной задачи.

### 6.2. Жесты отмены (двухэтапная защита)
* **Тост:** свайп в сторону или вниз закрывает мгновенно.
}
```

#### Б. Простой запуск фоновой задачи (совместимый API)
```kotlin
DynamicIslandManager.startTask(
    id = "export_project",
    title = "Экспорт проекта",
    subtitle = "MyGame.catrobat",
    progress = 0, // -1 для бесконечного волнистого лоадера
    cancellable = true,
    onCancel = { cancelExportJob() }
)

// Обновление прогресса и текста
DynamicIslandManager.updateTask(
    id = "export_project",
    progress = 65,
    subtitle = "Упаковка звуков..."
)

// Успешное завершение (удаляет задачу и показывает тост успеха)
DynamicIslandManager.completeTask(
    id = "export_project",
    successTitle = "Проект экспортирован",
    successSubtitle = "Сохранено в Загрузки"
)

// Завершение с ошибкой
DynamicIslandManager.failTask(
    id = "export_project",
    errorTitle = "Не удалось экспортировать",
    errorSubtitle = "Недостаточно памяти"
)
```

#### В. Продвинутый конструктор задач (`IslandTask`)
Используйте `startTask(IslandTask(...))` и `updateTask(id) { it.copy(...) }` для сложных процессов (сборка APK, Kove AI, импорт 3D, компиляция):

```kotlin
DynamicIslandManager.startTask(
    IslandTask(
        id = "apk_build",
        title = "Сборка APK",
        subtitle = "Подпись и упаковка DEX",
        accentColor = 0xFF7CC4FF.toInt(),
        // Варианты иконки: MorphingLoader, Icon(resId, tintColor, pulse), CustomCanvas(...)
        visual = IslandVisual.MorphingLoader,
        // Варианты шкалы: WavyBar(0..100), IndeterminateWave, Steps(current, total), None
        progressMode = IslandProgressMode.Steps(current = 2, total = 4),
        // Чипы метаданных в раскрытой карточке
        badges = listOf("arm64-v8a", "Release", "24.8 МБ"),
        // Текст слева в футере карточки
        footerMeta = "Шаг 2 из 4: компиляция ресурсов",
        // Произвольные кнопки справа в футере
        actions = listOf(
            IslandAction("Лог", IslandActionStyle.TONAL, dismissAfterClick = true) {
                openBuildLogDialog()
            },
            IslandAction("Отменить", IslandActionStyle.DANGER) {
                DynamicIslandManager.cancelTask("apk_build")
            }
        ),
        // Опциональный кастомный View внутри раскрытой карточки (например, мини-превью или лог)
        customBody = { ctx -> createMiniLogView(ctx) },
        cancellable = true,
        onCancel = { stopGradleWorker() }
    )
)
```

---

## 7. Чек-лист перед завершением работы над любым экраном

Перед тем как считать экран или компонент готовым, проверьте:
1. **Нет ли запрещённых классов?** (`MaterialSwitch`, `MaterialDivider`, отсутствующие импорты `MotionKit`).
2. **Все ли поля ввода используют `Widget.NewCatroid.Input`?** Нет ли жёлтого hover на десктопе/планшете (`defaultFocusHighlightEnabled="false"`).
3. **Сгруппированы ли настройки?** Все списки настроек разбиты на смысловые группы по 2–5 элементов с `MotionKit.applyExpressiveGroup(...)` и зазором `3dp`.
4. **Стрелки `›` стоят только там, где нужно?** Есть у переходов/диалогов, отсутствуют у мгновенных переключателей.
5. **Учтён ли Dynamic Island?** Внизу скроллируемых экранов есть `paddingBottom="112dp"` и `clipToPadding="false"`.
6. **Есть ли обратная связь?** Все интерактивные кнопки/плитки имеют `applySpringTouch()`, а длительные операции и уведомления выведены через `DynamicIslandManager`.