# WMS 数据库设计

## 1. 设计范围

本设计面向当前项目的 Java 17 + Spring Boot 3 + MySQL 8 技术栈，覆盖：

- 商品、仓库、库位基础数据
- 实时库存
- 入库单及入库明细
- 出库单及出库明细（选做功能预留）
- 库存流水（用于审计和问题追踪）
- 按日期生成入库/出库单号

完整建表脚本见 [`database/schema-mysql.sql`](../database/schema-mysql.sql)。

## 2. 核心关系

```mermaid
erDiagram
    PRODUCTS ||--o{ INVENTORY : "持有"
    WAREHOUSES ||--o{ LOCATIONS : "包含"
    LOCATIONS ||--o{ INVENTORY : "存放"
    INBOUND_ORDERS ||--|{ INBOUND_ORDER_ITEMS : "包含"
    PRODUCTS ||--o{ INBOUND_ORDER_ITEMS : "入库商品"
    LOCATIONS ||--o{ INBOUND_ORDER_ITEMS : "目标库位"
    OUTBOUND_ORDERS ||--|{ OUTBOUND_ORDER_ITEMS : "包含"
    PRODUCTS ||--o{ OUTBOUND_ORDER_ITEMS : "出库商品"
    LOCATIONS ||--o{ OUTBOUND_ORDER_ITEMS : "来源库位"
    PRODUCTS ||--o{ STOCK_MOVEMENTS : "产生流水"
    LOCATIONS ||--o{ STOCK_MOVEMENTS : "发生地点"
```

## 3. 表职责

| 表 | 职责 | 关键约束 |
|---|---|---|
| `products` | 商品主数据 | `sku` 唯一；被库存/单据引用时禁止物理删除 |
| `warehouses` | 仓库主数据 | `code` 唯一 |
| `locations` | 库位主数据 | `code` 全局唯一；必须属于一个仓库 |
| `inventory` | 某商品在某库位的当前结存 | `(product_id, location_id)` 唯一；数量不能小于 0 |
| `inbound_orders` | 入库单头 | `order_no` 唯一 |
| `inbound_order_items` | 入库明细 | 数量必须大于 0；关联商品和库位 |
| `outbound_orders` | 出库单头 | 为选做出库功能预留 |
| `outbound_order_items` | 出库明细 | 数量必须大于 0；关联商品和库位 |
| `stock_movements` | 每次库存增减流水 | 保存变动前后数量和来源单据，可追溯但不可随意修改 |
| `order_sequences` | 每日单号流水 | `(order_type, biz_date)` 唯一，保证并发生成单号不重复 |

## 4. 与模板参考结构相比的调整

### 库存和明细使用 `location_id`

模板用 `location_code` 保存库存关系，Java 实体甚至没有声明数据库外键。正式结构改用不可变的 `location_id`：

- 数据库能检查库位是否真实存在；
- 库位编码修改不会破坏库存和历史单据关系；
- JOIN 使用整数键，索引更小；
- API 仍接收和返回 `locationCode`，Service 查询编码后转换为 `location_id`。

单据明细另外保存 `product_sku`、`product_name`、`location_code` 快照。主数据以后改名或改编码时，历史单据展示仍保持创建时的内容。

### 数据库约束阻止孤儿数据

所有业务外键均采用 `ON DELETE RESTRICT`。因此有关联库存或单据明细的商品不能被物理删除，这与任务 3 的业务校验形成双重保护。应用层仍应先查询关联库存并返回友好错误，不能把数据库异常直接暴露给前端。

### 当前库存与库存流水分离

`inventory` 是查询用的实时结存，`stock_movements` 是审计用的不可变事件。创建入库单时，在同一数据库事务中依次：

1. 创建单头和明细；
2. 原子新增或累加库存；
3. 写入库存流水；
4. 将单据状态置为 `COMPLETED`；
5. 提交事务。

任一步失败都回滚，避免“有入库单但库存没增加”或反向不一致。

## 5. 索引设计

- `products.uk_products_sku`：SKU 唯一查询及删除校验。
- `products.idx_products_name`：商品名称前缀查询。`LIKE '%关键字%'` 无法稳定利用普通 B-Tree；数据量明显增长后应考虑 MySQL FULLTEXT 或搜索引擎。
- `locations.idx_locations_warehouse_code`：按仓库加载库位并按编码排序/过滤。
- `inventory.uk_inventory_product_location`：保证一个商品在一个库位只有一条结存。
- `inventory.idx_inventory_location_product`：库存按仓库筛选时，先从仓库定位库位，再关联库存。
- 单据表的 `(status, created_at)`：支持状态筛选和时间倒序分页。
- 单据明细的 `order_id`：快速读取订单详情。
- 流水表的 `(product_id, location_id, created_at)` 与 `(source_type, source_id)`：支持库存追溯。

库存列表推荐查询路径：`inventory -> products -> locations -> warehouses`。分页必须在 SQL 层完成，不要先查全量数据再在 Java 内存中截取。

## 6. 并发与事务建议

### 入库累加

可使用 MySQL 原子 UPSERT：

```sql
INSERT INTO inventory(product_id, location_id, quantity)
VALUES (?, ?, ?)
ON DUPLICATE KEY UPDATE
    quantity = quantity + VALUES(quantity),
    updated_at = CURRENT_TIMESTAMP(3);
```

唯一键使并发首次入库同一“商品 + 库位”时也只产生一条库存记录。

### 出库扣减

使用条件更新避免超卖：

```sql
UPDATE inventory
SET quantity = quantity - ?, updated_at = CURRENT_TIMESTAMP(3)
WHERE product_id = ?
  AND location_id = ?
  AND quantity >= ?;
```

受影响行数为 `0` 表示库存不足或库存记录不存在，整个出库事务应回滚。这比“先查数量、再更新”更能抵抗并发竞争。

### 单号生成

在事务中对 `order_sequences` 对应日期记录执行 UPSERT，再读取当前值并格式化为 `IN-YYYYMMDD-XXX`。`order_no` 的唯一索引是最后一道防线。由于格式只有三位流水号，每种单据每天最多 999 张；达到上限应明确报错，不能回绕。

## 7. 状态约定

- 库位：`FREE`、`OCCUPIED`、`DISABLED`
- 入库/出库单：`DRAFT`、`COMPLETED`、`CANCELLED`
- 流水类型：`INBOUND`、`OUTBOUND`、`ADJUST_IN`、`ADJUST_OUT`

MySQL 使用 `CHECK` 约束兜底，Java 层建议使用枚举并在状态变更处做状态机校验。当前需求创建入库单即更新库存，因此成功创建后的状态直接为 `COMPLETED`。

## 8. 落地注意事项

- 生产环境不要使用 Hibernate `ddl-auto=update` 管理结构，建议使用 Flyway 或 Liquibase 执行版本化迁移。
- 金额未出现在当前需求中，因此本设计不加入价格字段；后续若加入采购成本，应使用 `DECIMAL`，不能使用浮点数。
- 当前接口数量是整数，库存采用 `BIGINT UNSIGNED`。如果未来支持重量、长度等可拆分单位，再统一改为 `DECIMAL(18, 3)`。
- 时间字段使用 `DATETIME(3)`，应用与数据库统一时区；对外 API 使用带时区的 ISO 8601 时间。
- 列表使用稳定排序，例如 `ORDER BY updated_at DESC, id DESC`，避免翻页时记录顺序漂移。

