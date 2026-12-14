package com.ek.app.account;

import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * One-off, safe to repeat. Hibernate adds the account_id columns but never drops old constraints or fills old rows,
 * so on start this (1) drops the old "one per channel/month" unique constraints that would stop a second seller
 * from uploading the same month, and (2) gives every row that has no owner to the owner account (the admin).
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class AccountDataMigration implements ApplicationRunner {

    private static final List<String> TABLES = List.of("pnl_upload", "pnl_channel_line", "pnl_channel_sku_map",
            "pnl_item_cost", "pnl_expense");

    private final JdbcTemplate jdbc;
    private final AccountService accounts;

    @Value("${account.legacy-owner:admin@nexo.com}")
    private String legacyOwner;

    @Override
    public void run(ApplicationArguments args) {
        dropOldConstraint("pnl_channel_sku_map", "uq_pnl_sku_map");
        dropOldConstraint("pnl_item_cost", "uq_pnl_item_cost");
        dropOldConstraint("pnl_upload", "uq_pnl_upload");

        Long owner = null;
        for (String t : TABLES) {
            try {
                Integer orphans = jdbc.queryForObject("select count(*) from " + t + " where account_id is null", Integer.class);
                if (orphans == null || orphans == 0) continue;
                if (owner == null) owner = accounts.findOrCreate(legacyOwner, Account.ROLE_ADMIN).getId();
                int n = jdbc.update("update " + t + " set account_id = ? where account_id is null", owner);
                log.info("Gave {} existing {} rows to {}", n, t, legacyOwner);
            } catch (RuntimeException e) {
                log.warn("Could not assign owners in {}: {}", t, e.getMessage());
            }
        }
    }

    private void dropOldConstraint(String table, String name) {
        try {
            jdbc.execute("alter table " + table + " drop constraint if exists " + name);
        } catch (RuntimeException e) {
            log.warn("Could not drop {}.{}: {}", table, name, e.getMessage());
        }
    }
}
