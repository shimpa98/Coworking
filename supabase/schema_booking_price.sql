-- Сумма брони (копейки) и валюта — снимок на момент создания (из тарифа локации).
ALTER TABLE public.bookings
  ADD COLUMN IF NOT EXISTS total_price_minor integer NULL;

ALTER TABLE public.bookings
  ADD COLUMN IF NOT EXISTS currency text NULL;

COMMENT ON COLUMN public.bookings.total_price_minor IS 'Стоимость брони в минимальных единицах валюты (как price_hour_minor у локации)';
COMMENT ON COLUMN public.bookings.currency IS 'Валюта строки счёта, обычно как у локации';
