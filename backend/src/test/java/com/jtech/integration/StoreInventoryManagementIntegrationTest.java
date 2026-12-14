package com.jtech.integration;

import com.jtech.integration.support.BaseIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@DisplayName("Store & Inventory Management — Integration Tests")
@TestClassOrder(ClassOrderer.OrderAnnotation.class)
class StoreInventoryManagementIntegrationTest extends BaseIntegrationTest {

    private long item;
    private String path;
    private final Map<String, Object> order = Map.of("requestId", key, "expectedPrice", 30);

    @BeforeEach
    void catalog() {
        db.update("update user_account set coin_balance=100 where id=?", uid);
        item = insert("""
            insert into store_item(item_type,name,image_url,image_public_id,coin_price)
            values('BADGE',?,'https://example.test/badge.png',?,30)
            """, key, key);
        path = "/store/" + item + "/redeem";
    }

    @Nested
    @Order(1)
    @DisplayName("1. REDEEM ITEM")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class RedeemItem {
        @Test
        @Order(5)
        @DisplayName("TC_SIM_RD_005 — Admin creates a store item and a student redeems it")
        void tc_sim_rd_005() throws Exception {
            var uploader = org.mockito.Mockito.mock(com.cloudinary.Uploader.class);
            org.mockito.Mockito.when(cloud.uploader()).thenReturn(uploader);
            org.mockito.Mockito.when(uploader.upload(org.mockito.Mockito.any(byte[].class), org.mockito.Mockito.anyMap()))
                .thenReturn(Map.of("secure_url", "https://example.test/badge.png", "public_id", key + "new"));
            var info = Map.of("itemType", "BADGE", "name", key + "new", "description", "Class reward",
                "coinPrice", 30, "status", "ACTIVE");
            ok(admin, multipart("/admin/rewards/items")
                .file(new org.springframework.mock.web.MockMultipartFile("item", "", "application/json", json.writeValueAsBytes(info)))
                .file(new org.springframework.mock.web.MockMultipartFile("image", "badge.png", "image/png",
                    Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII="))));
            long created = number("select id from store_item where name=?", key + "new");
            send(student, "POST", "/store/" + created + "/redeem", order);
            assertTrue(read(student, "/inventory").toString().contains(key + "new"));
            assertEquals(70, balance());
        }

        @Test
        @Order(1)
        @DisplayName("TC_SIM_RD_001 — Purchase updates wallet inventory and transaction history")
        void tc_sim_rd_001() throws Exception {
            send(student, "POST", path, order);
            assertEquals(70, balance());
            assertEquals(1, transactions());
            assertTrue(read(student, "/inventory").toString().contains(key));
            assertTrue(read(student, "/coins").toString().contains("STORE"));
        }

        @Test
        @Order(2)
        @DisplayName("TC_SIM_RD_002 — Retrying the same request spends coins once")
        void tc_sim_rd_002() throws Exception {
            send(student, "POST", path, order);
            send(student, "POST", path, order);
            assertEquals(70, balance());
            assertEquals(1, transactions());
        }

        @Test
        @Order(3)
        @DisplayName("TC_SIM_RD_003 — Insufficient balance leaves inventory unchanged")
        void tc_sim_rd_003() throws Exception {
            perform(other, body("POST", path, order)).andExpect(status().isConflict());
            assertTrue(read(other, "/inventory").isEmpty());
        }

        @Test
        @Order(4)
        @DisplayName("TC_SIM_RD_004 — Stale price prevents a debit")
        void tc_sim_rd_004() throws Exception {
            db.update("update store_item set coin_price=40 where id=?", item);
            perform(student, body("POST", path, order)).andExpect(status().isConflict());
            assertEquals(100, balance());
            assertEquals(0, transactions());
        }
    }

    @Nested
    @Order(2)
    @DisplayName("2. EQUIP ITEM")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class EquipItem {
        @Test
        @Order(1)
        @DisplayName("TC_SIM_EQ_001 — Equip a purchased badge")
        void tc_sim_eq_001() throws Exception {
            send(student, "POST", path, order);
            send(student, "PUT", "/inventory/" + item + "/equipment", Map.of("equipped", true));
            assertEquals(1, number("select count(*) from user_inventory where user_id=? and is_equipped=true", uid));
        }
    }
}
