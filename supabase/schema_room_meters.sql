-- План комнаты в метрах: габариты и размер места.
-- Выполнить в Supabase SQL Editor после schema_room_photo.sql (или рядом с rooms).

ALTER TABLE public.rooms
  ADD COLUMN IF NOT EXISTS length_m double precision NOT NULL DEFAULT 10,
  ADD COLUMN IF NOT EXISTS width_m double precision NOT NULL DEFAULT 10,
  ADD COLUMN IF NOT EXISTS seat_width_m double precision NOT NULL DEFAULT 0.5,
  ADD COLUMN IF NOT EXISTS seat_depth_m double precision NOT NULL DEFAULT 0.5,
  ADD COLUMN IF NOT EXISTS door_width_m double precision NOT NULL DEFAULT 1;

COMMENT ON COLUMN public.rooms.length_m IS 'Длина плана комнаты по оси X, м (ограничивающий прямоугольник)';
COMMENT ON COLUMN public.rooms.width_m IS 'Ширина плана по оси Y, м';
COMMENT ON COLUMN public.rooms.seat_width_m IS 'Ширина места на плане, м';
COMMENT ON COLUMN public.rooms.seat_depth_m IS 'Глубина места на плане, м';
COMMENT ON COLUMN public.rooms.door_width_m IS 'Ширина двери на плане (отрезок), м';

-- Координаты shape и plan_x/plan_y в метрах (X — вдоль length_m, Y — вниз по экрану; при миграции из 0…1: x_m = x·L, y_m = (1−y)·W).
-- Старые значения 0..1 можно один раз пересчитать в приложении или здесь (пример для прямоугольника по умолчанию):
-- UPDATE public.rooms SET length_m = 10, width_m = 10 WHERE length_m IS NULL;
