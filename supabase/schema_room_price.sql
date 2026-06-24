-- Тариф бронирования привязан к комнате (при NULL можно падать обратно на локацию в приложении).
ALTER TABLE public.rooms
  ADD COLUMN IF NOT EXISTS price_hour_minor integer NULL;

ALTER TABLE public.rooms
  ADD COLUMN IF NOT EXISTS currency text NULL;

COMMENT ON COLUMN public.rooms.price_hour_minor IS 'Почасовая стоимость в минимальных единицах валюты; приоритет над тарифом локации';
COMMENT ON COLUMN public.rooms.currency IS 'Валюта тарифа комнаты';
