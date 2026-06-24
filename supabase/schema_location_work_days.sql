-- Рабочие дни локации: битовая маска (бит 0 = понедельник … бит 6 = воскресенье).
-- 127 = все дни; 31 = пн–пт.

ALTER TABLE public.locations
  ADD COLUMN IF NOT EXISTS work_days_mask integer NOT NULL DEFAULT 127;

COMMENT ON COLUMN public.locations.work_days_mask IS
  'Дни работы: bit0=Пн … bit6=Вс. 127 = ежедневно.';
