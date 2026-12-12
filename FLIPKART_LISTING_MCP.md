# Flipkart Listing MCP (v0.1)

An MCP server inside ec-agent at `POST /mcp`, so an AI assistant (Claude Desktop, your own agents) can list and create Flipkart listings.

No new libraries: it is plain Spring MVC + Jackson + the OkHttp client already in the project.

## Tools

| Tool | Type | Flipkart API |
|---|---|---|
| `flipkart_search_listings` | read | `POST /sellers/listings/v3/search` (500 per page, `page_id` / `next_page_id`) |
| `flipkart_get_listings` | read | `GET /sellers/listings/v3/{sku-ids}` (max 10 SKUs) |
| `flipkart_prepare_new_listing` | safe, sends nothing | Validates and builds the `POST /sellers/listings/v3` payload, returns a `draft_id` |
| `flipkart_confirm_new_listing` | write | Sends the approved draft to `POST /sellers/listings/v3` |

Creating a listing always takes two steps. The AI must show the prepared payload and you approve it before anything reaches Flipkart. Drafts expire after 30 minutes and can be used once.

## Files added / changed

```
src/main/java/com/ek/app/flipkart/FlipkartAuthService.java        OAuth token (client credentials, cached)
src/main/java/com/ek/app/flipkart/FlipkartApiException.java
src/main/java/com/ek/app/flipkart/listing/FlipkartListingClient.java
src/main/java/com/ek/app/flipkart/listing/ListingDraftService.java  validation + prepare/confirm
src/main/java/com/ek/app/mcp/server/McpTool.java
src/main/java/com/ek/app/mcp/server/McpToolProvider.java
src/main/java/com/ek/app/mcp/server/FlipkartListingTools.java
src/main/java/com/ek/app/mcp/server/McpServerController.java      JSON-RPC: initialize, ping, tools/list, tools/call
src/main/java/com/ek/app/SecurityConfig.java                       /mcp permitted (it checks X-MCP-Key itself)
src/main/resources/application.properties                         flipkart.app.*, mcp.server.api-key
```

New tools later (inventory, price, Meesho...) = add another `McpToolProvider` bean. The controller picks it up automatically.

## Setup

1. Environment variables (never commit these):

   ```
   FLIPKART_APP_ID=...        # Seller Hub > Manage API > your app
   FLIPKART_APP_SECRET=...
   MCP_API_KEY=<long random string>   # e.g. openssl rand -hex 32
   ```

   `FLIPKART_TOKEN` still works and takes priority if set. If `MCP_API_KEY` is empty, `/mcp` rejects every call.

2. Build and run: `mvn spring-boot:run`

3. Test with curl:

   ```bash
   KEY=$MCP_API_KEY
   curl -s localhost:8080/mcp -H "Content-Type: application/json" -H "X-MCP-Key: $KEY" \
     -d '{"jsonrpc":"2.0","id":1,"method":"tools/list"}'

   curl -s localhost:8080/mcp -H "Content-Type: application/json" -H "X-MCP-Key: $KEY" \
     -d '{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"flipkart_search_listings","arguments":{"listing_status":"ACTIVE"}}}'
   ```

## Connect Claude Desktop

Claude Desktop > Settings > Developer > Edit Config (`claude_desktop_config.json`):

```json
{
  "mcpServers": {
    "earendel-flipkart": {
      "command": "npx",
      "args": ["-y", "mcp-remote", "http://localhost:8080/mcp", "--header", "X-MCP-Key:${MCP_API_KEY}"],
      "env": { "MCP_API_KEY": "<same key as the server>" }
    }
  }
}
```

Needs Node.js. Restart Claude Desktop, then ask: *"Show my active Flipkart listings."*

## Creating a listing: what you need

- **`product_id` (FSN)** - the product must already exist in Flipkart's catalog. The API creates *your listing* on an existing product. A brand-new product that isn't in Flipkart's catalog still has to be created in Seller Hub first.
- SKU, MRP, selling price, HSN (toys: 9503), Flipkart GST tax code, location ID, stock, manufacturer name + address.
- Default `listing_status` is `INACTIVE`, so a new listing does not go live until you switch it on.
- If the SKU already exists, Flipkart **overwrites** that listing.

## Verify against Flipkart's docs before the first real create

Flipkart's documentation isn't fully consistent, so check these on a test SKU:

- Price field name: code sends `price.selling_price` (as in the Listing API reference sample). One page shows `sellingPrice`. If Flipkart returns an attribute error on price, change it in `ListingDraftService`.
- `fulfillment_profile` values: code defaults to `NON_FBF`. Confirm the value for your account.
- Shape of `manufacturer_details` / `packer_details` (sent as a list of "name, address" strings).
- `GET /sellers/listings/v3/{sku-ids}` path and the token URL `/oauth-service/oauth/token?grant_type=client_credentials&scope=Seller_Api`.

Flipkart can answer HTTP 200 and still fail individual SKUs, so read each SKU's `status` and `attribute_errors` in the confirm result.

## Exposing it beyond your PC

Keep `/mcp` on localhost or behind Tailscale. If you ever expose it publicly, put it behind HTTPS and rotate `MCP_API_KEY`.
