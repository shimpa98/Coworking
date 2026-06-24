# Postman — проверка токена (простой вариант)

Импорт: `Postman_Admin_Auth.postman_collection.json`

В запросе **1. Вход** в теле укажите свой email и пароль админа:

```json
{"email":"ваш@email.ru","password":"ваш_пароль"}
```

Порядок: **1 → 2 → 3**.

---

## 1. Вход

- **POST** `https://kiwikbovdphughrydyol.supabase.co/auth/v1/token?grant_type=password`
- Header: `apikey` = anon-ключ
- Body (как выше)

Ответ: `access_token` — коллекция сама сохранит его в `token`.

---

## 2. Без токена (для записки)

- **GET** `.../auth/v1/user`
- Header: только `apikey`
- **Без** `Authorization`

Ответ: **401**, в теле примерно: `{"message":"JWT expired"}` или `"No authorization header"`.

---

## 3. С токеном (для записки)

- **GET** тот же URL
- Headers: `apikey` + `Authorization: Bearer <token>`

Ответ: **200**, тело например:

```json
{
  "id": "uuid",
  "email": "admin@test.ru",
  "role": "authenticated"
}
```

---

## Таблица для записки

| № | Токен | Код | Что в ответе |
|---|-------|-----|----------------|
| 1 | нет | 401 | ошибка доступа |
| 2 | есть | 200 | email и id пользователя |

Скриншоты ответов запросов **2** и **3** — достаточно для примера с токеном и без.
