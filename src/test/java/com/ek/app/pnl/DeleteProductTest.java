package com.ek.app.pnl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import com.ek.app.account.AccountService;
import com.ek.app.security.JwtService;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Deleting a product removes its cost history; listings still linked to it block the delete unless forced. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("Delete a product")
class DeleteProductTest {

    @Autowired MockMvc mvc;
    @Autowired AccountService accounts;
    @Autowired JwtService jwt;
    @Autowired ObjectMapper json;

    private String seller(String email) {
        accounts.signInWithGoogle(email, "sub-" + email, "T", null);
        return "Bearer " + jwt.generateToken(email, List.of(new SimpleGrantedAuthority("ROLE_SELLER")));
    }

    private void cost(String t, String sku, String from) throws Exception {
        mvc.perform(put("/api/pnl/costs").header("Authorization", t).contentType(MediaType.APPLICATION_JSON)
                .content("{\"itemSku\":\"" + sku + "\",\"costPrice\":50,\"saleGstRate\":18" + (from == null ? "" : ",\"effectiveFrom\":\"" + from + "\"") + "}"))
                .andExpect(status().isOk());
    }

    private void map(String t, String channelSku, String... items) throws Exception {
        StringBuilder b = new StringBuilder();
        for (String i : items) b.append(b.length() == 0 ? "" : ",").append("{\"itemSku\":\"").append(i).append("\",\"qty\":1}");
        mvc.perform(put("/api/pnl/mappings").header("Authorization", t).contentType(MediaType.APPLICATION_JSON)
                .content("{\"channel\":\"FLIPKART\",\"channelSku\":\"" + channelSku + "\",\"items\":[" + b + "]}")).andExpect(status().isOk());
    }

    private String list(String path, String t) throws Exception {
        return mvc.perform(get(path).header("Authorization", t)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    @Test
    void deletesTheWholeCostHistoryOfAnUnlinkedProduct() throws Exception {
        String t = seller("del1@example.com");
        cost(t, "DEL_A", null);
        cost(t, "DEL_A", "2026-11-01");
        cost(t, "KEEP_B", null);
        mvc.perform(delete("/api/pnl/costs").param("itemSku", "DEL_A").header("Authorization", t)).andExpect(status().isOk());
        String costs = list("/api/pnl/costs", t);
        assertFalse(costs.contains("DEL_A"), "every cost row of the product is gone");
        assertTrue(costs.contains("KEEP_B"), "other products stay");
    }

    @Test
    void aLinkedProductIsRefusedUntilForcedThenOnlyItsLinkGoes() throws Exception {
        String t = seller("del2@example.com");
        cost(t, "LNK_A", null);
        cost(t, "LNK_B", null);
        map(t, "LISTING_1", "LNK_A");
        map(t, "COMBO_1", "LNK_A", "LNK_B");

        var refused = mvc.perform(delete("/api/pnl/costs").param("itemSku", "LNK_A").header("Authorization", t))
                .andExpect(status().isConflict()).andReturn().getResponse().getContentAsString();
        assertTrue(refused.contains("2 marketplace listings"), refused);
        assertTrue(list("/api/pnl/costs", t).contains("LNK_A"), "nothing was deleted by the refused call");

        mvc.perform(delete("/api/pnl/costs").param("itemSku", "LNK_A").param("force", "true").header("Authorization", t))
                .andExpect(status().isOk());
        assertFalse(list("/api/pnl/costs", t).contains("LNK_A"));
        String maps = list("/api/pnl/mappings", t);
        assertFalse(maps.contains("\"itemSku\":\"LNK_A\""), "links to the deleted product are removed");
        assertTrue(maps.contains("COMBO_1") && maps.contains("LNK_B"), "a combo keeps its other product");
        assertFalse(maps.contains("LISTING_1"), "a listing that only sold the deleted product is now unmapped");
    }

    @Test
    void anotherSellersProductIsNotFoundAndNotTouched() throws Exception {
        String a = seller("del3a@example.com");
        String b = seller("del3b@example.com");
        cost(a, "ISO_DEL", null);
        mvc.perform(delete("/api/pnl/costs").param("itemSku", "ISO_DEL").param("force", "true").header("Authorization", b))
                .andExpect(status().isBadRequest());
        assertTrue(list("/api/pnl/costs", a).contains("ISO_DEL"), "Alice still has her product");
        assertEquals(401, mvc.perform(delete("/api/pnl/costs").param("itemSku", "ISO_DEL")).andReturn().getResponse().getStatus());
    }
}
