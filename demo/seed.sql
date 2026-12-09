-- Запускать через psql после применения миграций Flyway в отдельной БД *_demo.
\set ON_ERROR_STOP on

BEGIN;

DO $demo$
DECLARE
    demo_password_hash CONSTANT text := '$2a$10$OXLyGeWpH7SNlNQcCWT3FOdNp1KYRwfj.D23hovGg/p/TK30wHVdy';
    demo_admin_email CONSTANT text := 'admin@demo.eventplanner.test';
    demo_organizer_email CONSTANT text := 'organizer@demo.eventplanner.test';
    demo_helper_email CONSTANT text := 'helper@demo.eventplanner.test';
    demo_guest_email CONSTANT text := 'guest@demo.eventplanner.test';
    demo_invitee_email CONSTANT text := 'invitee@demo.eventplanner.test';
    organizer_id bigint;
    helper_id bigint;
    guest_id bigint;
    invitee_id bigint;
    picnic_type integer;
    birthday_type integer;
    trip_type integer;
    products_category integer;
    drinks_category integer;
    equipment_category integer;
    kg_unit integer;
    litre_unit integer;
    pack_unit integer;
    picnic_template_id bigint;
    picnic_id bigint;
    birthday_id bigint;
    archive_id bigint;
    meat_task_id bigint;
    water_task_id bigint;
    dishes_task_id bigint;
    archive_task_id bigint;
    picnic_date timestamp := CURRENT_DATE + interval '10 days 13 hours';
    first_option_date timestamp := CURRENT_DATE + interval '14 days 17 hours';
    second_option_date timestamp := CURRENT_DATE + interval '15 days 18 hours';
    archive_date timestamp := CURRENT_DATE - interval '7 days' + interval '10 hours';
BEGIN
    IF right(current_database(), 5) <> '_demo' THEN
        RAISE EXCEPTION 'Демонстрационные данные разрешено загружать только в базу с суффиксом _demo';
    END IF;

    -- Сериализуем параллельные запуски, а существующие демо-данные сохраняем.
    PERFORM pg_advisory_xact_lock(5807412);
    IF EXISTS (SELECT 1 FROM users WHERE email = demo_admin_email)
        AND EXISTS (SELECT 1 FROM users WHERE email = demo_organizer_email)
        AND EXISTS (SELECT 1 FROM users WHERE email = demo_helper_email)
        AND EXISTS (SELECT 1 FROM users WHERE email = demo_guest_email)
        AND EXISTS (SELECT 1 FROM users WHERE email = demo_invitee_email) THEN
        RAISE NOTICE 'Демонстрационные аккаунты уже существуют. Данные не изменены.';
        RETURN;
    END IF;

    SELECT type_id INTO STRICT picnic_type FROM event_types WHERE name = 'Пикник';
    SELECT type_id INTO STRICT birthday_type FROM event_types WHERE name = 'День рождения';
    SELECT type_id INTO STRICT trip_type FROM event_types WHERE name = 'Поход';
    SELECT category_id INTO STRICT products_category FROM task_categories WHERE name = 'Продукты';
    SELECT category_id INTO STRICT drinks_category FROM task_categories WHERE name = 'Напитки';
    SELECT category_id INTO STRICT equipment_category FROM task_categories WHERE name = 'Инвентарь';
    SELECT unit_id INTO STRICT kg_unit FROM units_of_measure WHERE short_name = 'кг';
    SELECT unit_id INTO STRICT litre_unit FROM units_of_measure WHERE short_name = 'л';
    SELECT unit_id INTO STRICT pack_unit FROM units_of_measure WHERE short_name = 'упак.';
    SELECT t.template_id INTO STRICT picnic_template_id
    FROM event_templates t
    JOIN users u ON u.user_id = t.creator_id
    WHERE t.title = 'Пикник' AND t.is_system AND u.email = 'admin@eventplanner.ru';

    INSERT INTO users (email, password_hash, first_name, last_name, role)
    VALUES (demo_admin_email, demo_password_hash, 'Марина', 'Соколова', 'ROLE_ADMIN');

    INSERT INTO users (email, password_hash, first_name, last_name)
    VALUES (demo_organizer_email, demo_password_hash, 'Анна', 'Орлова')
    RETURNING user_id INTO organizer_id;

    INSERT INTO users (email, password_hash, first_name, last_name)
    VALUES (demo_helper_email, demo_password_hash, 'Николай', 'Волков')
    RETURNING user_id INTO helper_id;

    INSERT INTO users (email, password_hash, first_name, last_name)
    VALUES (demo_guest_email, demo_password_hash, 'Дмитрий', 'Лебедев')
    RETURNING user_id INTO guest_id;

    INSERT INTO users (email, password_hash, first_name, last_name)
    VALUES (demo_invitee_email, demo_password_hash, 'Елена', 'Миронова')
    RETURNING user_id INTO invitee_id;

    INSERT INTO friendships (sender_id, receiver_id, status)
    VALUES (organizer_id, helper_id, 'ACCEPTED'),
           (organizer_id, guest_id, 'ACCEPTED'),
           (invitee_id, organizer_id, 'PENDING');

    INSERT INTO events (creator_id, template_id, type_id, title, description, status, final_date, final_location)
    VALUES (organizer_id, picnic_template_id, picnic_type, 'Пикник у озера',
            'Совместная закупка продуктов и подготовка площадки.', 'CONFIRMED', picnic_date, 'Берег озера, беседка № 3')
    RETURNING event_id INTO picnic_id;

    INSERT INTO events (creator_id, type_id, title, description, status)
    VALUES (organizer_id, birthday_type, 'День рождения Анны',
            'Выбираем дату и место встречи.', 'VOTING')
    RETURNING event_id INTO birthday_id;

    INSERT INTO events (creator_id, type_id, title, description, status, final_date, final_location, created_at)
    VALUES (helper_id, trip_type, 'Поход выходного дня',
            'Завершённое мероприятие для демонстрации истории.', 'COMPLETED', archive_date,
            'Лесной маршрут', archive_date - interval '7 days')
    RETURNING event_id INTO archive_id;

    INSERT INTO event_members (event_id, user_id, role, invitation_status, invited_at)
    VALUES (picnic_id, organizer_id, 'ORGANIZER', 'ACCEPTED', CURRENT_TIMESTAMP),
           (picnic_id, helper_id, 'HELPER', 'ACCEPTED', CURRENT_TIMESTAMP),
           (picnic_id, guest_id, 'GUEST', 'ACCEPTED', CURRENT_TIMESTAMP),
           (picnic_id, invitee_id, 'GUEST', 'INVITED', CURRENT_TIMESTAMP),
           (birthday_id, organizer_id, 'ORGANIZER', 'ACCEPTED', CURRENT_TIMESTAMP),
           (birthday_id, helper_id, 'GUEST', 'ACCEPTED', CURRENT_TIMESTAMP),
           (birthday_id, guest_id, 'GUEST', 'ACCEPTED', CURRENT_TIMESTAMP),
           (archive_id, helper_id, 'ORGANIZER', 'ACCEPTED', archive_date - interval '7 days'),
           (archive_id, organizer_id, 'GUEST', 'ACCEPTED', archive_date - interval '7 days'),
           (archive_id, guest_id, 'GUEST', 'ACCEPTED', archive_date - interval '7 days');

    INSERT INTO event_options (event_id, option_type, option_value)
    VALUES (birthday_id, 'DATE_TIME', to_char(first_option_date, 'YYYY-MM-DD"T"HH24:MI:SS')),
           (birthday_id, 'DATE_TIME', to_char(second_option_date, 'YYYY-MM-DD"T"HH24:MI:SS')),
           (birthday_id, 'LOCATION', 'Кафе у парка'),
           (birthday_id, 'LOCATION', 'Домик на турбазе');

    INSERT INTO votes (user_id, option_id)
    SELECT helper_id, option_id
    FROM event_options
    WHERE event_id = birthday_id AND (option_type = 'DATE_TIME' OR option_value = 'Кафе у парка')
    UNION ALL
    SELECT guest_id, option_id
    FROM event_options
    WHERE event_id = birthday_id
      AND option_value IN (to_char(second_option_date, 'YYYY-MM-DD"T"HH24:MI:SS'), 'Домик на турбазе');

    INSERT INTO tasks (event_id, author_id, category_id, unit_id, title, description, required_quantity, estimated_cost)
    VALUES (picnic_id, organizer_id, products_category, kg_unit, 'Мясо для гриля',
            'Закупку разделили на 4 и 6 кг.', 10, 5000)
    RETURNING task_id INTO meat_task_id;

    INSERT INTO tasks (event_id, author_id, category_id, unit_id, title, description, required_quantity, estimated_cost)
    VALUES (picnic_id, helper_id, drinks_category, litre_unit, 'Питьевая вода',
            'Нужно 10 л, свободный объём можно забронировать на защите.', 10, 450)
    RETURNING task_id INTO water_task_id;

    INSERT INTO tasks (event_id, author_id, category_id, unit_id, title, required_quantity, estimated_cost)
    VALUES (picnic_id, organizer_id, equipment_category, pack_unit, 'Посуда и салфетки', 2, 600)
    RETURNING task_id INTO dishes_task_id;

    INSERT INTO tasks (event_id, author_id, category_id, unit_id, title, description, required_quantity, estimated_cost, status)
    VALUES (picnic_id, guest_id, products_category, kg_unit, 'Овощи для гриля',
            'Предложение гостя ожидает решения организатора или помощника.', 3, 900, 'PENDING');

    INSERT INTO tasks (event_id, author_id, category_id, unit_id, title, required_quantity, estimated_cost)
    VALUES (archive_id, helper_id, drinks_category, litre_unit, 'Вода в дорогу', 6, 300)
    RETURNING task_id INTO archive_task_id;

    INSERT INTO task_assignments (task_id, user_id, allocated_quantity, actual_expense, status, created_at, completed_at)
    VALUES (meat_task_id, helper_id, 4, 1840, 'COMPLETED', CURRENT_TIMESTAMP - interval '2 days', CURRENT_TIMESTAMP - interval '1 day'),
           (meat_task_id, guest_id, 6, 2760, 'COMPLETED', CURRENT_TIMESTAMP - interval '2 days', CURRENT_TIMESTAMP - interval '1 day'),
           (dishes_task_id, organizer_id, 2, 650, 'COMPLETED', CURRENT_TIMESTAMP - interval '1 day', CURRENT_TIMESTAMP),
           (water_task_id, helper_id, 6, 0, 'BOOKED', CURRENT_TIMESTAMP, NULL),
           (water_task_id, guest_id, 4, 0, 'CANCELLED', CURRENT_TIMESTAMP - interval '1 day', NULL),
           (archive_task_id, helper_id, 6, 300, 'CONFIRMED_ON_SITE', archive_date - interval '2 days', archive_date);

    INSERT INTO chat_messages (event_id, sender_id, message_text, sent_at)
    VALUES (picnic_id, organizer_id, 'Беседка забронирована. Встречаемся у главного входа.', CURRENT_TIMESTAMP - interval '3 hours'),
           (picnic_id, helper_id, 'Мои 4 кг мяса куплены, сумму добавил в смету.', CURRENT_TIMESTAMP - interval '2 hours'),
           (picnic_id, guest_id, 'Предложил овощи для гриля. Кто сможет привезти оставшуюся воду?', CURRENT_TIMESTAMP - interval '1 hour');
END
$demo$;

COMMIT;
