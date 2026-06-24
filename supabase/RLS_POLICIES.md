# Политики RLS (Row Level Security) для дипломного проекта Coworking

> **Важно:** это файл **Markdown (.md)**, а не SQL. В Supabase SQL Editor его **нельзя** выполнять целиком (строки с `#`, таблицы и т.д. дадут ошибку `syntax error at or near "#"`).  
> Готовый к запуску скрипт: **`RLS_POLICIES_apply.sql`** (тот же каталог `supabase/`).

### Режим без RLS

Для учёбы/прототипа можно **не включать** RLS и **не выполнять** `RLS_POLICIES_apply.sql`: API с `anon` + JWT по-прежнему отдаёт данные, если таблицы открыты для роли `authenticated` / `anon` в настройках Supabase. Минус — контроль доступа только в приложении; для защиты диплома в записке опишите, что RLS планируется на этапе внедрения.

Документ описывает **сценарии доступа** и **рекомендуемые** политики. SQL в блоках ниже — для копирования вручную или сверки с `RLS_POLICIES_apply.sql`.

## Общие принципы

| Роль в приложении | Идентификация |
|-------------------|---------------|
| Любой пользователь | `auth.uid()` = `users.id` (или совпадение с `auth.users`) |
| Владелец локации | `locations.owner_id = auth.uid()` |
| Клиент брони | `bookings.user_id = auth.uid()` |
| Участник команды | строка в `team_members` с `user_id = auth.uid()` |

Рекомендация: для таблиц с RLS использовать **отдельные политики** на `SELECT` / `INSERT` / `UPDATE` / `DELETE`, а не одну «магическую» на `ALL`.

---

## 1. `users`

- **SELECT**: пользователь видит свою строку и (опционально) профили коллег по `team_members`.
- **UPDATE**: только своя строка.
- **INSERT**: при первой регистрации (через триггер `auth.users` → `public.users` или из приложения с проверкой `id = auth.uid()`).

```sql
ALTER TABLE public.users ENABLE ROW LEVEL SECURITY;

CREATE POLICY users_select_self ON public.users
  FOR SELECT USING (id = auth.uid());

CREATE POLICY users_update_self ON public.users
  FOR UPDATE USING (id = auth.uid()) WITH CHECK (id = auth.uid());
```

---

## 2. `locations`

- **Каталог (клиент)**: только `is_published = true` (после миграции `schema_admin_rls_triggers.sql`).
- **Админка**: полный CRUD по строкам с `owner_id = auth.uid()`.

```sql
ALTER TABLE public.locations ENABLE ROW LEVEL SECURITY;

CREATE POLICY locations_select_published ON public.locations
  FOR SELECT USING (is_published = true OR owner_id = auth.uid());

CREATE POLICY locations_insert_owner ON public.locations
  FOR INSERT WITH CHECK (owner_id = auth.uid());

CREATE POLICY locations_update_owner ON public.locations
  FOR UPDATE USING (owner_id = auth.uid()) WITH CHECK (owner_id = auth.uid());

CREATE POLICY locations_delete_owner ON public.locations
  FOR DELETE USING (owner_id = auth.uid());
```

---

## 3. `rooms`, `seats`

Доступ следует за локацией: изменять может владелец локации; читать комнаты/места клиенту нужно для плана зала.

```sql
-- Пример: rooms
CREATE POLICY rooms_select_visible ON public.rooms
  FOR SELECT USING (
    EXISTS (
      SELECT 1 FROM public.locations l
      WHERE l.id = rooms.location_id
        AND (l.is_published = true OR l.owner_id = auth.uid())
    )
  );

CREATE POLICY rooms_all_owner ON public.rooms
  FOR ALL USING (
    EXISTS (
      SELECT 1 FROM public.locations l
      WHERE l.id = rooms.location_id AND l.owner_id = auth.uid()
    )
  ) WITH CHECK (
    EXISTS (
      SELECT 1 FROM public.locations l
      WHERE l.id = rooms.location_id AND l.owner_id = auth.uid()
    )
  );
```

Аналогично `seats` через join на `rooms.location_id`.

---

## 4. `bookings`

- **INSERT**: `user_id = auth.uid()`.
- **SELECT**: свои брони + (для календаря команды) брони с `team_id`, где пользователь в `team_members`.
- **UPDATE**: отмена только своей брони (или расширить правила для админа локации).

```sql
CREATE POLICY bookings_insert_self ON public.bookings
  FOR INSERT WITH CHECK (user_id = auth.uid());

CREATE POLICY bookings_select_own_or_team ON public.bookings
  FOR SELECT USING (
    user_id = auth.uid()
    OR (
      team_id IS NOT NULL
      AND EXISTS (
        SELECT 1 FROM public.team_members tm
        WHERE tm.team_id = bookings.team_id AND tm.user_id = auth.uid()
      )
    )
  );

CREATE POLICY bookings_update_own_cancel ON public.bookings
  FOR UPDATE
  USING (user_id = auth.uid())
  WITH CHECK (user_id = auth.uid());
```

Серверные **триггеры** (`schema_admin_rls_triggers.sql`) дополняют RLS: пересечения, целостность `seat`/`room`/`location`.

---

## 5. `teams`, `team_members`

- Создание команды → владелец команды в `teams.owner_id`; участники в `team_members`.
- **SELECT** `team_members`: только свои команды.
- **INSERT** участника: `can_manage_members` или `owner` (логика уже в приложении; политика должна это отражать).

Примеры см. в `schema_team_collab.sql` (избранное/недавние/комментарии задач).

---

## 6. `tasks`, `task_comments`

- Задачи: читать/создавать участники команды (`team_id` совпадает).
- Комментарии: политики из `schema_team_collab.sql` (`task_comments_*`).

---

## 7. `location_favorites`, `location_recent`

Уже в `schema_extensions.sql`: только `user_id = auth.uid()`.

---

## 8. RPC статистики

Функции `admin_stats_room_load` / `admin_stats_top_locations` объявлены с **`SECURITY INVOKER`** и фильтром `locations.owner_id = auth.uid()`: отдельные политики RLS на `bookings` для «чужих» строк не требуются — агрегация идёт внутри функции под правами вызывающего. Убедитесь, что роль `authenticated` имеет `GRANT EXECUTE` (скрипт выдаёт).

---

## Проверка перед сдачей диплома

1. Включить RLS на всех публичных таблицах с персональными данными.
2. Пройти сценарии: гость → только опубликованные локации; чужой `owner_id` → 0 строк при SELECT.
3. Попытка `INSERT bookings` с чужим `user_id` → отклоняется политикой.
4. Два пересекающихся `active` бронирования одного места → ошибка триггера.

Этот файл можно приложить к пояснительной записке как **описание модели безопасности**.

**Исполняемый SQL:** [`RLS_POLICIES_apply.sql`](./RLS_POLICIES_apply.sql) — только его нужно гонять в SQL Editor (после миграций таблиц). Политики для `tasks`, `task_comments`, `location_favorites`, `location_recent`, `teams` — в соответствующих скриптах (`schema_team_collab.sql`, `schema_extensions.sql`) или добавьте вручную по сценарию приложения.
