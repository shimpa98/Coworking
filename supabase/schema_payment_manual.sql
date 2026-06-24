-- Ручное подтверждение оплаты администратором локации.
-- Выполнить в SQL Editor Supabase после основных миграций.

-- 1) Колонки
ALTER TABLE public.bookings
  ADD COLUMN IF NOT EXISTS payment_status text NOT NULL DEFAULT 'pending';

ALTER TABLE public.bookings
  ADD COLUMN IF NOT EXISTS payment_confirmed_at timestamptz NULL;

ALTER TABLE public.bookings
  ADD COLUMN IF NOT EXISTS payment_confirmed_by uuid NULL;

DO $$
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
    WHERE conname = 'bookings_payment_status_chk'
  ) THEN
    ALTER TABLE public.bookings
      ADD CONSTRAINT bookings_payment_status_chk
      CHECK (payment_status IN ('pending', 'paid', 'rejected'));
  END IF;
END $$;

DO $$
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
    WHERE conname = 'bookings_payment_confirmed_by_fkey'
  ) THEN
    ALTER TABLE public.bookings
      ADD CONSTRAINT bookings_payment_confirmed_by_fkey
      FOREIGN KEY (payment_confirmed_by) REFERENCES public.users (id) ON DELETE SET NULL;
  END IF;
END $$;

CREATE INDEX IF NOT EXISTS bookings_location_payment_idx
  ON public.bookings (location_id, payment_status);

-- Существующие строки получат payment_status = 'pending' (DEFAULT).
-- Один раз после применения скрипта выполните вручную, чтобы старые брони считались оплаченными:
-- UPDATE public.bookings SET payment_status = 'paid';

-- 2) RPC: подтвердить оплату (только владелец локации)
CREATE OR REPLACE FUNCTION public.confirm_booking_payment(p_booking_id uuid)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
  UPDATE public.bookings b
  SET
    payment_status = 'paid',
    payment_confirmed_at = now(),
    payment_confirmed_by = auth.uid()
  WHERE b.id = p_booking_id
    AND b.status = 'active'
    AND b.cancelled_at IS NULL
    AND b.payment_status = 'pending'
    AND EXISTS (
      SELECT 1 FROM public.locations l
      WHERE l.id = b.location_id AND l.owner_id = auth.uid()
    );

  IF NOT FOUND THEN
    RAISE EXCEPTION 'confirm_booking_payment: бронь не найдена или нет прав';
  END IF;
END;
$$;

-- 3) RPC: отклонить оплату — отмена брони
CREATE OR REPLACE FUNCTION public.reject_booking_payment(p_booking_id uuid, p_reason text DEFAULT NULL)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
  UPDATE public.bookings b
  SET
    payment_status = 'rejected',
    status = 'cancelled',
    cancelled_at = now(),
    cancellation_reason = COALESCE(NULLIF(trim(p_reason), ''), 'Оплата не подтверждена администратором')
  WHERE b.id = p_booking_id
    AND b.status = 'active'
    AND b.cancelled_at IS NULL
    AND b.payment_status = 'pending'
    AND EXISTS (
      SELECT 1 FROM public.locations l
      WHERE l.id = b.location_id AND l.owner_id = auth.uid()
    );

  IF NOT FOUND THEN
    RAISE EXCEPTION 'reject_booking_payment: бронь не найдена или нет прав';
  END IF;
END;
$$;

REVOKE ALL ON FUNCTION public.confirm_booking_payment(uuid) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.reject_booking_payment(uuid, text) FROM PUBLIC;

GRANT EXECUTE ON FUNCTION public.confirm_booking_payment(uuid) TO authenticated;
GRANT EXECUTE ON FUNCTION public.reject_booking_payment(uuid, text) TO authenticated;
