# NewCatroid Design System Contract (Material 1.2.1 + XML)

## 1. Технические ограничения (СТРОГО — иначе сборка упадёт)
- Версия Material: **com.google.android.material:material:1.2.1**.
- ЗАПРЕЩЕНО использовать классы и атрибуты Material 3:
  - `Theme.Material3.*`, `Widget.Material3.*`
  - `MaterialSwitch`, `LinearProgressIndicator`, `CircularProgressIndicator`, `MaterialDivider`, `SearchBar`
  - Атрибуты `?attr/colorSurfaceContainer*`, `?attr/colorOnSurfaceVariant`, `?attr/colorPrimaryContainer`
- Разрешённые компоненты: `MaterialCardView`, `MaterialButton`, `MaterialButtonToggleGroup`, `TextInputLayout` (`OutlinedBox`), `Chip`, `ChipGroup`, `SwitchMaterial`, `ShapeableImageView`, `BottomSheetDialog`, стандартный `ProgressBar`.
- Все экраны наследуются от `Theme.MaterialComponents.NoActionBar.Bridge` (`Catroid`) или `Theme.NewCatroid.*`.

## 2. Палитра (использовать ТОЛЬКО ресурсы, без хардкода `#HEX` в layout XML)
- Фон экрана: `@color/app_background` (`#0F1115`)
- Статус-бар / нижний слой: `@color/app_background_dark` (`#0A0C10`)
- Тулбар / верхние панели: `@color/toolbar_background` (`#14171F`)
- Карточки / секции / диалоги: `@color/surface_card` (`#1A1D24`)
- Вторичные кнопки / поля: `@color/button_background` (`#222733`)
- Обводка карточек (1dp вместо тяжёлых теней): `@color/nc_outline` (`#2D323E`)
- Главный акцент: `@color/accent` (`#8AB4F8`), текст на акцентной кнопке: `@color/nc_on_accent` (`#0F1115`)
- Основной текст: `@color/nc_text_primary` (`#F1F3F4`)
- Второстепенный текст / хинты / неактивные иконки: `@color/nc_text_secondary` (`#9AA0A6`)
- Опасное действие (удаление): `@color/nc_danger` (`#F28B82`), фон опасной кнопки: `@color/nc_danger_container` (`#332022`)
- Успех: `@color/nc_success` (`#81C995`)
- Цвета кирпичиков (`brick_color_*`) и редактора формул (`formula_editor_*`) НЕ МЕНЯТЬ.

## 3. Сетка, радиусы и компоненты
- Отступы строго из `nc_design_system.xml`: `@dimen/nc_space_xs` (4dp), `nc_space_s` (8dp), `nc_space_m` (12dp), `nc_space_l` (16dp), `nc_space_xl` (24dp).
- Только 3 радиуса скругления:
  - `@dimen/nc_radius_s` (10dp) — мелкие кнопки, поля ввода, чипы.
  - `@dimen/nc_radius_m` (16dp) — карточки, секции настроек.
  - `@dimen/nc_radius_l` (24dp) — диалоги, BottomSheet.
- Готовые стили (обязательны к использованию):
  - Карточки-секции: `@style/Widget.NewCatroid.Card`
  - Главная кнопка (капсула): `@style/Widget.NewCatroid.Button.Primary`
  - Вторичная кнопка: `@style/Widget.NewCatroid.Button.Secondary`
  - Кнопка удаления: `@style/Widget.NewCatroid.Button.Danger`
  - Поля ввода: `@style/Widget.NewCatroid.Input`
  - Тумблеры: `@style/Widget.NewCatroid.Switch` (не смешивать CheckBox и Switch для однотипных настроек).
- Никакого обрезанного текста (`ellipsize` в переключателях): длинные группы кнопок делать прокручиваемыми, в две строки или с короткими подписями.

## 4. Анимации, отклик и загрузки
- На все важные кнопки и карточки вешать `MotionKit.applySpringTouch(view)` (Kotlin: `view.applySpringTouch()`).
- Не анимировать `width`, `height`, `padding`, `margin` — только `translationX/Y`, `scaleX/Y`, `alpha`, `rotation`.
- Блокирующие `ProgressDialog` и `AlertDialog` с крутилкой ЗАПРЕЩЕНЫ для фоновых операций. Использовать `DynamicIslandManager.showProgress(...)`, `updateProgress(...)`, `showSuccess(...)`, `showError(...)`.
- Любая операция дольше 150 мс обязана сразу давать визуальный отклик.

## 5. Защита мышечной памяти (ОБЯЗАТЕЛЬНО)
- НЕ переносить существующие кнопки в другие углы экрана и не менять порядок пунктов меню.
- НЕ менять структуру навигации и количество кликов до ключевых действий.
- НЕ менять `android:id` существующих View (иначе сломаются ViewBinding и Java-код).
- НЕ менять геометрию и хитбоксы кирпичиков в редакторе скриптов.
