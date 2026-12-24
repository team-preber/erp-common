CREATE TABLE test_purchase_orders (
    id BIGINT PRIMARY KEY,
    warehouse_id BIGINT NOT NULL,
    quantity INTEGER NOT NULL,
    status VARCHAR(20) NOT NULL
);

-- 같은 주문의 입고는 새 eventId로 와도 한 번만 반영된다(업무 키).
CREATE TABLE test_stock_movements (
    purchase_order_id BIGINT PRIMARY KEY,
    warehouse_id BIGINT NOT NULL,
    quantity INTEGER NOT NULL
);
