# Kiểm thử widget "Doanh thu hôm nay" (Android)

Widget Glance hiển thị tên cửa hàng, doanh thu hôm nay và số đơn, đọc trực tiếp từ database của app. Nhân viên (vai trò staff) không thấy số tiền trên widget. App yêu cầu widget cập nhật sau mỗi đơn bán/hủy và khi nhận đơn qua LAN.

## Các bước test

1. **Tạo dữ liệu trước**: mở app, tạo cửa hàng (bật dữ liệu mẫu), bán 1 đơn theo fixture: Mì Hảo Hảo ×5, Coca-Cola ×2, Oreo ×1 → tổng 57.500 đ.
2. **Thêm widget**: nhấn giữ khoảng trống trên Home Screen → **Widgets** → tìm **Quầy Tạp Hóa** → kéo widget **Doanh thu hôm nay** ra màn hình, chọn kích thước.
3. **Kiểm tra hiển thị**: widget hiện tên cửa hàng, **57.500 đ**, "1 đơn hôm nay".
4. **Kiểm tra cập nhật**: bán thêm 1 đơn 10.000 đ → widget đổi thành **67.500 đ**, "2 đơn hôm nay". Hủy đơn → quay về 57.500 đ / 1 đơn. Nếu launcher chậm cập nhật, chờ vài giây hoặc chạm vào widget để mở app rồi quay lại.
5. **Chạm widget**: chạm vào widget → app mở vào màn hình chính của cửa hàng.
6. **Vai trò nhân viên**: ghép máy nhân viên qua LAN, thêm widget trên máy nhân viên → widget không hiện số tiền doanh thu.

## Nếu widget không cập nhật

- Widget hiện 0 đ / chưa có cửa hàng: mở app một lần, chọn đúng cửa hàng đang dùng, bán 1 đơn rồi xem lại.
- Một số launcher (đặc biệt khi bật tiết kiệm pin) trì hoãn cập nhật widget: tắt chế độ tiết kiệm pin khi test, hoặc gỡ widget thêm lại.
