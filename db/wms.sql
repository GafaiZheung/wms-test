/*
 Navicat Premium Data Transfer

 Source Server         : yx
 Source Server Type    : MySQL
 Source Server Version : 80013 (8.0.13)
 Source Host           : localhost:3306
 Source Schema         : wms

 Target Server Type    : MySQL
 Target Server Version : 80013 (8.0.13)
 File Encoding         : 65001

 Date: 17/08/2026 18:03:31
*/

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- ----------------------------
-- Table structure for inbound_order_items
-- ----------------------------
DROP TABLE IF EXISTS `inbound_order_items`;
CREATE TABLE `inbound_order_items`  (
  `id` bigint(20) UNSIGNED NOT NULL AUTO_INCREMENT,
  `order_id` bigint(20) UNSIGNED NOT NULL,
  `line_no` int(10) UNSIGNED NOT NULL,
  `product_id` bigint(20) UNSIGNED NOT NULL,
  `location_id` bigint(20) UNSIGNED NOT NULL,
  `quantity` bigint(20) NOT NULL,
  `product_sku` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '创建单据时的SKU快照',
  `product_name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '创建单据时的商品名称快照',
  `location_code` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '创建单据时的库位编码快照',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_inbound_items_order_line`(`order_id` ASC, `line_no` ASC) USING BTREE,
  INDEX `idx_inbound_items_product`(`product_id` ASC) USING BTREE,
  INDEX `idx_inbound_items_location`(`location_id` ASC) USING BTREE,
  CONSTRAINT `fk_inbound_items_location` FOREIGN KEY (`location_id`) REFERENCES `locations` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `fk_inbound_items_order` FOREIGN KEY (`order_id`) REFERENCES `inbound_orders` (`id`) ON DELETE CASCADE ON UPDATE RESTRICT,
  CONSTRAINT `fk_inbound_items_product` FOREIGN KEY (`product_id`) REFERENCES `products` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '入库单明细' ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of inbound_order_items
-- ----------------------------

-- ----------------------------
-- Table structure for inbound_orders
-- ----------------------------
DROP TABLE IF EXISTS `inbound_orders`;
CREATE TABLE `inbound_orders`  (
  `id` bigint(20) UNSIGNED NOT NULL AUTO_INCREMENT,
  `order_no` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `supplier_name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `status` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT 'DRAFT',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_inbound_orders_order_no`(`order_no` ASC) USING BTREE,
  INDEX `idx_inbound_orders_status_created`(`status` ASC, `created_at` ASC, `id` ASC) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '入库单' ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of inbound_orders
-- ----------------------------

-- ----------------------------
-- Table structure for inventory
-- ----------------------------
DROP TABLE IF EXISTS `inventory`;
CREATE TABLE `inventory`  (
  `id` bigint(20) UNSIGNED NOT NULL AUTO_INCREMENT,
  `product_id` bigint(20) UNSIGNED NOT NULL,
  `location_id` bigint(20) UNSIGNED NOT NULL,
  `quantity` bigint(20) NOT NULL,
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_inventory_product_location`(`product_id` ASC, `location_id` ASC) USING BTREE,
  INDEX `idx_inventory_location_product`(`location_id` ASC, `product_id` ASC) USING BTREE,
  INDEX `idx_inventory_updated_at`(`updated_at` ASC, `id` ASC) USING BTREE,
  CONSTRAINT `fk_inventory_location` FOREIGN KEY (`location_id`) REFERENCES `locations` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `fk_inventory_product` FOREIGN KEY (`product_id`) REFERENCES `products` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE = InnoDB AUTO_INCREMENT = 8 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '实时库存结存' ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of inventory
-- ----------------------------
INSERT INTO `inventory` VALUES (3, 1, 1, 150, '2026-08-17 18:11:33.607', '2026-08-17 18:11:33.595');
INSERT INTO `inventory` VALUES (4, 1, 2, 80, '2026-08-17 18:11:33.620', '2026-08-17 18:11:33.618');
INSERT INTO `inventory` VALUES (5, 2, 1, 300, '2026-08-17 18:11:33.624', '2026-08-17 18:11:33.623');
INSERT INTO `inventory` VALUES (6, 3, 2, 5, '2026-08-17 18:11:33.628', '2026-08-17 18:11:33.627');
INSERT INTO `inventory` VALUES (7, 4, 1, 8, '2026-08-17 18:11:33.632', '2026-08-17 18:11:33.631');

-- ----------------------------
-- Table structure for locations
-- ----------------------------
DROP TABLE IF EXISTS `locations`;
CREATE TABLE `locations`  (
  `id` bigint(20) UNSIGNED NOT NULL AUTO_INCREMENT,
  `warehouse_id` bigint(20) UNSIGNED NOT NULL,
  `code` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `status` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT 'FREE',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_locations_code`(`code` ASC) USING BTREE,
  INDEX `idx_locations_warehouse_code`(`warehouse_id` ASC, `code` ASC) USING BTREE,
  CONSTRAINT `fk_locations_warehouse` FOREIGN KEY (`warehouse_id`) REFERENCES `warehouses` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE = InnoDB AUTO_INCREMENT = 5 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '仓库库位' ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of locations
-- ----------------------------
INSERT INTO `locations` VALUES (1, 1, 'WH-A-01-01', 'OCCUPIED', '2026-08-17 18:04:41.186', '2026-08-17 18:04:41.186');
INSERT INTO `locations` VALUES (2, 1, 'WH-A-01-02', 'OCCUPIED', '2026-08-17 18:04:41.197', '2026-08-17 18:04:41.197');
INSERT INTO `locations` VALUES (3, 1, 'WH-A-02-01', 'FREE', '2026-08-17 18:04:41.200', '2026-08-17 18:04:41.200');
INSERT INTO `locations` VALUES (4, 2, 'WH-B-01-01', 'FREE', '2026-08-17 18:04:41.203', '2026-08-17 18:04:41.203');

-- ----------------------------
-- Table structure for order_sequences
-- ----------------------------
DROP TABLE IF EXISTS `order_sequences`;
CREATE TABLE `order_sequences`  (
  `order_type` varchar(10) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT 'IN/OUT',
  `biz_date` date NOT NULL,
  `current_value` int(10) UNSIGNED NOT NULL DEFAULT 0,
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`order_type`, `biz_date`) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '按业务日期生成单号的流水' ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of order_sequences
-- ----------------------------

-- ----------------------------
-- Table structure for outbound_order_items
-- ----------------------------
DROP TABLE IF EXISTS `outbound_order_items`;
CREATE TABLE `outbound_order_items`  (
  `id` bigint(20) UNSIGNED NOT NULL AUTO_INCREMENT,
  `order_id` bigint(20) UNSIGNED NOT NULL,
  `line_no` int(10) UNSIGNED NOT NULL,
  `product_id` bigint(20) UNSIGNED NOT NULL,
  `location_id` bigint(20) UNSIGNED NOT NULL,
  `quantity` bigint(20) UNSIGNED NOT NULL,
  `product_sku` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '创建单据时的SKU快照',
  `product_name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '创建单据时的商品名称快照',
  `location_code` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '创建单据时的库位编码快照',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_outbound_items_order_line`(`order_id` ASC, `line_no` ASC) USING BTREE,
  INDEX `idx_outbound_items_product`(`product_id` ASC) USING BTREE,
  INDEX `idx_outbound_items_location`(`location_id` ASC) USING BTREE,
  CONSTRAINT `fk_outbound_items_location` FOREIGN KEY (`location_id`) REFERENCES `locations` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `fk_outbound_items_order` FOREIGN KEY (`order_id`) REFERENCES `outbound_orders` (`id`) ON DELETE CASCADE ON UPDATE RESTRICT,
  CONSTRAINT `fk_outbound_items_product` FOREIGN KEY (`product_id`) REFERENCES `products` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '出库单明细' ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of outbound_order_items
-- ----------------------------

-- ----------------------------
-- Table structure for outbound_orders
-- ----------------------------
DROP TABLE IF EXISTS `outbound_orders`;
CREATE TABLE `outbound_orders`  (
  `id` bigint(20) UNSIGNED NOT NULL AUTO_INCREMENT,
  `order_no` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `customer_name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `status` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT 'DRAFT',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_outbound_orders_order_no`(`order_no` ASC) USING BTREE,
  INDEX `idx_outbound_orders_status_created`(`status` ASC, `created_at` ASC, `id` ASC) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '出库单' ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of outbound_orders
-- ----------------------------

-- ----------------------------
-- Table structure for products
-- ----------------------------
DROP TABLE IF EXISTS `products`;
CREATE TABLE `products`  (
  `id` bigint(20) UNSIGNED NOT NULL AUTO_INCREMENT,
  `name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `sku` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `unit` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '个',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_products_sku`(`sku` ASC) USING BTREE,
  INDEX `idx_products_name`(`name` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 6 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '商品主数据' ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of products
-- ----------------------------
INSERT INTO `products` VALUES (1, '蓝牙耳机 Pro', 'SKU-001', '个', '2026-08-17 18:04:41.104', '2026-08-17 18:04:41.104');
INSERT INTO `products` VALUES (2, 'Type-C 数据线', 'SKU-002', '条', '2026-08-17 18:04:41.134', '2026-08-17 18:04:41.134');
INSERT INTO `products` VALUES (3, '无线充电板', 'SKU-003', '个', '2026-08-17 18:04:41.149', '2026-08-17 18:04:41.149');
INSERT INTO `products` VALUES (4, '手机壳 透明款', 'SKU-004', '个', '2026-08-17 18:04:41.153', '2026-08-17 18:04:41.153');
INSERT INTO `products` VALUES (5, '屏幕保护膜', 'SKU-005', '张', '2026-08-17 18:04:41.156', '2026-08-17 18:04:41.156');

-- ----------------------------
-- Table structure for stock_movements
-- ----------------------------
DROP TABLE IF EXISTS `stock_movements`;
CREATE TABLE `stock_movements`  (
  `id` bigint(20) UNSIGNED NOT NULL AUTO_INCREMENT,
  `movement_type` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `product_id` bigint(20) UNSIGNED NOT NULL,
  `location_id` bigint(20) UNSIGNED NOT NULL,
  `quantity_change` bigint(20) NOT NULL COMMENT '入库为正，出库为负',
  `quantity_before` bigint(20) UNSIGNED NOT NULL,
  `quantity_after` bigint(20) UNSIGNED NOT NULL,
  `source_type` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT 'INBOUND_ORDER/OUTBOUND_ORDER/ADJUSTMENT',
  `source_id` bigint(20) UNSIGNED NOT NULL,
  `source_order_no` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_movements_product_location_time`(`product_id` ASC, `location_id` ASC, `created_at` ASC, `id` ASC) USING BTREE,
  INDEX `idx_movements_source`(`source_type` ASC, `source_id` ASC) USING BTREE,
  INDEX `fk_movements_location`(`location_id` ASC) USING BTREE,
  CONSTRAINT `fk_movements_location` FOREIGN KEY (`location_id`) REFERENCES `locations` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `fk_movements_product` FOREIGN KEY (`product_id`) REFERENCES `products` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '库存变动流水' ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of stock_movements
-- ----------------------------

-- ----------------------------
-- Table structure for warehouses
-- ----------------------------
DROP TABLE IF EXISTS `warehouses`;
CREATE TABLE `warehouses`  (
  `id` bigint(20) UNSIGNED NOT NULL AUTO_INCREMENT,
  `code` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_warehouses_code`(`code` ASC) USING BTREE,
  INDEX `idx_warehouses_name`(`name` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 3 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '仓库主数据' ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of warehouses
-- ----------------------------
INSERT INTO `warehouses` VALUES (1, 'WH-A', '广州主仓', '2026-08-17 18:04:41.166', '2026-08-17 18:04:41.166');
INSERT INTO `warehouses` VALUES (2, 'WH-B', '深圳保税仓', '2026-08-17 18:04:41.182', '2026-08-17 18:04:41.182');

SET FOREIGN_KEY_CHECKS = 1;
