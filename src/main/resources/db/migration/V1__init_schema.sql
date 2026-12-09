-- ========================================================
-- 1. ТАБЛИЦЫ-СПРАВОЧНИКИ (Integer / SERIAL)
-- ========================================================

-- Типы мероприятий
CREATE TABLE event_types (
    type_id SERIAL PRIMARY KEY,
    name VARCHAR(50) NOT NULL UNIQUE
);

-- Категории задач и расходов
CREATE TABLE task_categories (
    category_id SERIAL PRIMARY KEY,
    name VARCHAR(50) NOT NULL UNIQUE
);

-- Единицы измерения
CREATE TABLE units_of_measure (
    unit_id SERIAL PRIMARY KEY,
    short_name VARCHAR(10) NOT NULL UNIQUE,
    full_name VARCHAR(30) NOT NULL UNIQUE
);

-- ========================================================
-- 2. ПОЛЬЗОВАТЕЛИ И СОЦИАЛЬНЫЕ СВЯЗИ (Bigint / BIGSERIAL)
-- ========================================================

-- Пользователи системы
CREATE TABLE users (
    user_id BIGSERIAL PRIMARY KEY,
    email VARCHAR(100) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    first_name VARCHAR(50) NOT NULL,
    last_name VARCHAR(50) NOT NULL,
    phone VARCHAR(20),
    role VARCHAR(20) NOT NULL DEFAULT 'ROLE_USER',
    avatar_url VARCHAR(255),
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_users_role CHECK (role IN ('ROLE_USER', 'ROLE_ADMIN'))
);

-- Дружба и социальные контакты (M:N)
CREATE TABLE friendships (
    sender_id BIGINT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
    receiver_id BIGINT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (sender_id, receiver_id),
    CONSTRAINT chk_friendship_no_self CHECK (sender_id != receiver_id),
    CONSTRAINT chk_friendship_status CHECK (status IN ('PENDING', 'ACCEPTED', 'DECLINED'))
);

-- ========================================================
-- 3. ШАБЛОНЫ МЕРОПРИЯТИЙ
-- ========================================================

-- Шаблоны типовых событий
CREATE TABLE event_templates (
    template_id BIGSERIAL PRIMARY KEY,
    creator_id BIGINT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
    type_id INTEGER NOT NULL REFERENCES event_types(type_id) ON DELETE RESTRICT,
    title VARCHAR(100) NOT NULL,
    description TEXT,
    is_system BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_template_creator_title UNIQUE (creator_id, title)
);

-- Заготовки задач внутри шаблона
CREATE TABLE template_items (
    item_id BIGSERIAL PRIMARY KEY,
    template_id BIGINT NOT NULL REFERENCES event_templates(template_id) ON DELETE CASCADE,
    category_id INTEGER NOT NULL REFERENCES task_categories(category_id) ON DELETE RESTRICT,
    unit_id INTEGER NOT NULL REFERENCES units_of_measure(unit_id) ON DELETE RESTRICT,
    title VARCHAR(100) NOT NULL,
    recommended_quantity DECIMAL(10, 2) NOT NULL CHECK (recommended_quantity > 0),
    estimated_cost DECIMAL(10, 2) CHECK (estimated_cost >= 0),
    CONSTRAINT uq_template_item UNIQUE (template_id, title)
);

-- ========================================================
-- 4. МЕРОПРИЯТИЯ И УЧАСТНИКИ
-- ========================================================

-- Мероприятия
CREATE TABLE events (
    event_id BIGSERIAL PRIMARY KEY,
    creator_id BIGINT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
    template_id BIGINT REFERENCES event_templates(template_id) ON DELETE SET NULL,
    type_id INTEGER NOT NULL REFERENCES event_types(type_id) ON DELETE RESTRICT,
    title VARCHAR(100) NOT NULL,
    description TEXT,
    status VARCHAR(20) NOT NULL DEFAULT 'PLANNING',
    final_date TIMESTAMP,
    final_location VARCHAR(255),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_events_status CHECK (status IN ('PLANNING', 'VOTING', 'CONFIRMED', 'COMPLETED', 'CANCELLED'))
);

-- Участники мероприятий (M:N)
CREATE TABLE event_members (
    event_id BIGINT NOT NULL REFERENCES events(event_id) ON DELETE CASCADE,
    user_id BIGINT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
    role VARCHAR(20) NOT NULL DEFAULT 'GUEST',
    invitation_status VARCHAR(20) NOT NULL DEFAULT 'INVITED',
    invited_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (event_id, user_id),
    CONSTRAINT chk_event_member_role CHECK (role IN ('ORGANIZER', 'HELPER', 'GUEST')),
    CONSTRAINT chk_event_member_invitation CHECK (invitation_status IN ('INVITED', 'ACCEPTED', 'DECLINED'))
);

-- ========================================================
-- 5. ГОЛОСОВАНИЕ ЗА ДАТУ И ЛОКАЦИЮ
-- ========================================================

-- Опции для голосования
CREATE TABLE event_options (
    option_id BIGSERIAL PRIMARY KEY,
    event_id BIGINT NOT NULL REFERENCES events(event_id) ON DELETE CASCADE,
    option_type VARCHAR(20) NOT NULL,
    option_value VARCHAR(255) NOT NULL,
    CONSTRAINT chk_option_type CHECK (option_type IN ('DATE_TIME', 'LOCATION')),
    CONSTRAINT uq_event_option UNIQUE (event_id, option_type, option_value)
);

-- Голоса участников (M:N)
CREATE TABLE votes (
    user_id BIGINT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
    option_id BIGINT NOT NULL REFERENCES event_options(option_id) ON DELETE CASCADE,
    voted_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id, option_id)
);

-- ========================================================
-- 6. ЗАДАЧИ, БРОНИРОВАНИЕ И ЧАТ
-- ========================================================

-- Задачи чек-листа
CREATE TABLE tasks (
    task_id BIGSERIAL PRIMARY KEY,
    event_id BIGINT NOT NULL REFERENCES events(event_id) ON DELETE CASCADE,
    author_id BIGINT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
    category_id INTEGER NOT NULL REFERENCES task_categories(category_id) ON DELETE RESTRICT,
    unit_id INTEGER NOT NULL REFERENCES units_of_measure(unit_id) ON DELETE RESTRICT,
    title VARCHAR(100) NOT NULL,
    description TEXT,
    required_quantity DECIMAL(10, 2) NOT NULL CHECK (required_quantity > 0),
    estimated_cost DECIMAL(10, 2) CHECK (estimated_cost >= 0),
    deadline TIMESTAMP,
    status VARCHAR(20) NOT NULL DEFAULT 'APPROVED',
    CONSTRAINT chk_tasks_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED'))
);

-- Брони задач (долевое бронирование)
CREATE TABLE task_assignments (
    assignment_id BIGSERIAL PRIMARY KEY,
    task_id BIGINT NOT NULL REFERENCES tasks(task_id) ON DELETE CASCADE,
    user_id BIGINT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
    allocated_quantity DECIMAL(10, 2) NOT NULL CHECK (allocated_quantity > 0),
    actual_expense DECIMAL(10, 2) NOT NULL DEFAULT 0.00 CHECK (actual_expense >= 0),
    status VARCHAR(20) NOT NULL DEFAULT 'BOOKED',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMP,
    CONSTRAINT chk_assignment_status CHECK (status IN ('BOOKED', 'COMPLETED', 'CONFIRMED_ON_SITE', 'CANCELLED'))
);

-- Сообщения чата
CREATE TABLE chat_messages (
    message_id BIGSERIAL PRIMARY KEY,
    event_id BIGINT NOT NULL REFERENCES events(event_id) ON DELETE CASCADE,
    sender_id BIGINT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
    message_text TEXT NOT NULL,
    sent_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- ========================================================
-- 7. ИНДЕКСЫ ДЛЯ УСКОРЕНИЯ ВЫБОРОК
-- ========================================================
CREATE INDEX idx_events_creator ON events(creator_id);
CREATE INDEX idx_tasks_event ON tasks(event_id);
CREATE INDEX idx_assignments_task ON task_assignments(task_id);
CREATE INDEX idx_assignments_user ON task_assignments(user_id);
CREATE INDEX idx_chat_event ON chat_messages(event_id);
CREATE INDEX idx_members_user ON event_members(user_id);