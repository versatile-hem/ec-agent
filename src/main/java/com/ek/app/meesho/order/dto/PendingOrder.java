package com.ek.app.meesho.order.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * One pending Meesho sub-order. Customer delivery details ({@code delivery}) are deliberately not mapped.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record PendingOrder(
        @JsonProperty("sub_order_num") String subOrderNum,
        @JsonProperty("order_num") String orderNum,
        @JsonProperty("product_sku") String productSku,
        @JsonProperty("product_id") String productId,
        @JsonProperty("name") String productName,
        @JsonProperty("variation") String variation,
        @JsonProperty("quantity") Integer quantity,
        @JsonProperty("created_iso") String createdAt,
        @JsonProperty("expected_dispatch_date_iso") String expectedDispatchDate,
        @JsonProperty("sla_status") String slaStatus,
        @JsonProperty("grouping_key") String groupingKey,
        @JsonProperty("shipment_type") String shipmentType,
        @JsonProperty("label") Boolean labelGenerated,
        @JsonProperty("label_downloaded") Boolean labelDownloaded,
        @JsonProperty("is_manifested") Boolean manifested,
        @JsonProperty("is_express") Boolean express,
        @JsonProperty("auto_retrying_label_generation") Boolean autoRetryingLabelGeneration) {

    /** True when Meesho has not generated this order's label yet and is not already retrying it by itself. */
    public boolean needsLabelRequest() {
        return !Boolean.TRUE.equals(labelGenerated) && !Boolean.TRUE.equals(labelDownloaded)
                && !Boolean.TRUE.equals(autoRetryingLabelGeneration) && groupingKey != null;
    }
}
