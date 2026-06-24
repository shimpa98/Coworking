-- Обложка комнаты: публичный URL (Supabase Storage или внешняя ссылка).
-- Выполнить в Supabase SQL Editor после базовых миграций.

ALTER TABLE public.rooms
  ADD COLUMN IF NOT EXISTS photo_url TEXT;

COMMENT ON COLUMN public.rooms.photo_url IS 'URL изображения комнаты (обложка в каталоге)';
