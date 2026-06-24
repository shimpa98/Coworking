-- Синхронизация auth.users → public.users при регистрации.
-- Запуск: Supabase → SQL Editor → Run (postgres / service role).
--
-- Без этого скрипта запись в public.users создаётся только из приложения
-- при активной JWT-сессии. Если включено «Confirm email», сессии после signUp
-- нет — строка в users не появляется (и вход потом падает на проверке role).

-- ── 1. Триггер на новых пользователей Auth ─────────────────────────────────
CREATE OR REPLACE FUNCTION public.handle_new_user()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
  IF NEW.email IS NULL OR btrim(NEW.email) = '' THEN
    RETURN NEW;
  END IF;

  INSERT INTO public.users (id, email, role)
  VALUES (NEW.id, btrim(NEW.email), 'client')
  ON CONFLICT (id) DO UPDATE
  SET email = EXCLUDED.email
  WHERE public.users.email IS DISTINCT FROM EXCLUDED.email;

  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS on_auth_user_created ON auth.users;
CREATE TRIGGER on_auth_user_created
  AFTER INSERT ON auth.users
  FOR EACH ROW
  EXECUTE FUNCTION public.handle_new_user();

-- ── 2. Дозаполнить уже зарегистрированных (без строки в public.users) ───────
INSERT INTO public.users (id, email, role)
SELECT au.id, btrim(au.email), 'client'
FROM auth.users au
LEFT JOIN public.users u ON u.id = au.id
WHERE u.id IS NULL
  AND au.email IS NOT NULL
  AND btrim(au.email) <> '';

-- ── 3. RLS: разрешить INSERT своей строки (fallback из приложения при входе) ─
ALTER TABLE public.users ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS users_insert_self ON public.users;
CREATE POLICY users_insert_self ON public.users
  FOR INSERT WITH CHECK (id = auth.uid());

-- Проверка
SELECT count(*) AS auth_users FROM auth.users;
SELECT count(*) AS public_users FROM public.users;
