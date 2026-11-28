# analytics-service

Số liệu dashboard cho **Business** và **KOC**. Service không có DB: mỗi lần gọi, nó gom số từ campaign-service và payment-service (chỉ đọc), cache 5 phút theo người xem.

```
FE ──JWT──▶ analytics  GET /analytics/api/v1/business/me/overview?months=6
                 ├──JWT người xem──▶ campaign  GET /api/v1/stats/business/me   (campaign + task)
                 └──X-Internal-Secret▶ payment POST /api/v1/internal/stats/payouts/by-source   (lệnh chi SUCCEEDED theo task)
```

## API

| Method | Path | Ai gọi |
|---|---|---|
| GET | `/api/v1/business/me/overview?months=6` | BUSINESS (claim `business_profile_id`) |
| GET | `/api/v1/koc/me/overview?months=6` | KOC (claim `koc_profile_id`) |

`months` là số tháng gần nhất cho biểu đồ, gồm tháng hiện tại (1..24). Tháng tính theo giờ Việt Nam. Tiền là VND.

### Business

| Số | Cách tính |
|---|---|
| `totals.adSpend` | **Thực chi**: tổng lệnh chi `SUCCEEDED` (`sourceType=CAMPAIGN_TASK`, `sourceId`=task) cho task của mọi campaign |
| `totals.campaignsOpened` | campaign `READY_TO_RECRUIT` / `ACTIVE` / `COMPLETED` (không tính `DRAFT`, `CANCELLED`) |
| `totals.successfulOrders`, `orderRevenue` | đơn qua mã KOC — chưa có luồng mã giảm giá, luôn `0`, `ordersTracked=false` |
| `campaignsByStatus` | số campaign theo 3 trạng thái trên (biểu đồ tròn) |
| `campaigns[]` | từng campaign: `budget` (dự kiến) và `actualSpent` (thực chi) |
| `series[]` | theo tháng: `adSpend` (theo ngày hoàn tất lệnh chi), `campaignsOpened` (theo ngày tạo) |

```json
{ "from":"2026-06-01", "to":"2026-11-29",
  "totals": {"adSpend":3500000, "campaignsOpened":2, "successfulOrders":0, "orderRevenue":0},
  "campaignsByStatus": {"READY_TO_RECRUIT":0, "ACTIVE":1, "COMPLETED":1},
  "campaigns": [{"campaignId":"…", "name":"Trắng Da", "status":"ACTIVE", "budget":10000000, "actualSpent":1500000}],
  "series": [{"month":"2026-11", "adSpend":2500000, "campaignsOpened":1, "orders":0, "orderRevenue":0}],
  "ordersTracked": false, "unavailable": [] }
```

### KOC

| Số | Cách tính |
|---|---|
| `totals.campaignsJoined` | campaign đã join (có workspace), không tính `CANCELLED` |
| `totals.earned` | tổng lệnh chi `SUCCEEDED` cho KOC |
| `totals.pendingPayout` | lệnh chi `PENDING` / `PROCESSING` |
| `totals.avgScore` | trung bình **điểm mới nhất** ở các campaign đã join, đang `COMPLETED`, `end_date` trong 6 tháng gần nhất (1 chữ số thập phân; `null` nếu không có) |
| `scores[]` | từng điểm tính vào trung bình (biểu đồ đường theo `endDate`) |
| `series[]` | theo tháng: `earned`, `campaignsJoined` |

### Nguồn lỗi

Một nguồn lỗi hoặc chưa cấu hình thì số liên quan trả `null`, tên nguồn (`campaign` / `payment`) nằm trong `unavailable`, HTTP vẫn 200. Kết quả thiếu nguồn không cache. Campaign trả 403 → 403.

## Cấu hình

| Env | Ý nghĩa |
|---|---|
| `JWK_SET_URI` | JWKS identity-service |
| `CAMPAIGN_BASE_URL` | vd `http://campaign-service.dev-campaign-service.svc.cluster.local/campaign` |
| `PAYMENT_BASE_URL` | vd `http://payment-service.dev-payment-service.svc.cluster.local/payment` |
| `PAYMENT_INTERNAL_SECRET` | secret của payment-service (header `X-Internal-Secret`) |
| `OVERVIEW_CACHE_TTL` | mặc định `PT5M` |
| `SOURCES_TIMEOUT` | mặc định `PT3S` / lần gọi |

## Chạy local

```bash
./gradlew :apps:bootRun
./gradlew test
```

Swagger: `http://localhost:8093/swagger-ui.html`.
