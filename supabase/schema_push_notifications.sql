-- Уведомления БЕЗ Firebase / FCM / Expo.
-- Доставка: приложение периодически опрашивает Supabase (WorkManager, ReminderWorker).
-- Опционально: триггеры пишут сюда события (оплата, бронь команды) — Worker показывает локальный push.

CREATE TABLE IF NOT EXISTS public.notifications (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id UUID NOT NULL REFERENCES public.users (id) ON DELETE CASCADE,
  title TEXT NOT NULL DEFAULT 'Коворкинг',
  body TEXT NOT NULL,
  kind TEXT NOT NULL DEFAULT 'info',
  read_at TIMESTAMPTZ,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS notifications_user_unread_idx
  ON public.notifications (user_id, created_at DESC)
  WHERE read_at IS NULL;

ALTER TABLE public.notifications ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS notifications_select_own ON public.notifications;
CREATE POLICY notifications_select_own ON public.notifications
  FOR SELECT USING (auth.uid() = user_id);

DROP POLICY IF EXISTS notifications_update_own ON public.notifications;
CREATE POLICY notifications_update_own ON public.notifications
  FOR UPDATE USING (auth.uid() = user_id) WITH CHECK (auth.uid() = user_id);

-- INSERT только из SECURITY DEFINER триггеров (см. пример ниже) или service role.
-- Клиент не вставляет строки напрямую.

-- Пример: уведомление при подтверждении оплаты (раскомментируйте при необходимости)
/*
CREATE OR REPLACE FUNCTION public.notify_booking_payment_confirmed()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
  IF NEW.payment_status = 'paid'
     AND (OLD.payment_status IS DISTINCT FROM 'paid')
     AND NEW.user_id IS NOT NULL
     AND COALESCE(NEW.is_admin_block, false) = false THEN
    INSERT INTO public.notifications (user_id, title, body, kind)
    VALUES (
      NEW.user_id,
      'Оплата подтверждена',
      'Бронь подтверждена администратором.',
      'payment_confirmed'
    );
  END IF;
  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_notify_booking_payment ON public.bookings;
CREATE TRIGGER trg_notify_booking_payment
  AFTER UPDATE OF payment_status ON public.bookings
  FOR EACH ROW
  EXECUTE FUNCTION public.notify_booking_payment_confirmed();
*/
