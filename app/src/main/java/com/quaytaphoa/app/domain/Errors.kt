package com.quaytaphoa.app.domain

/** Business error codes from domain-v1 section 11. */
enum class DomainError(val code: String, val messageVi: String) {
    EMPTY_CART("EMPTY_CART", "Giỏ hàng đang trống"),
    DISCOUNT_EXCEEDS_SUBTOTAL("DISCOUNT_EXCEEDS_SUBTOTAL", "Giảm giá vượt quá tạm tính"),
    INSUFFICIENT_CASH("INSUFFICIENT_CASH", "Tiền khách đưa chưa đủ"),
    DUPLICATE_BARCODE("DUPLICATE_BARCODE", "Mã vạch đã tồn tại trong cửa hàng"),
    INVALID_PRICE("INVALID_PRICE", "Giá không hợp lệ"),
    INVALID_NAME("INVALID_NAME", "Tên sản phẩm không được để trống"),
    INVALID_QUANTITY("INVALID_QUANTITY", "Số lượng không hợp lệ"),
    PRODUCT_NOT_FOUND("PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm với mã này"),
    PERMISSION_DENIED("PERMISSION_DENIED", "Bạn không có quyền thực hiện thao tác này"),
    PRO_REQUIRED("PRO_REQUIRED", "Tính năng này cần gói Pro"),
    BACKUP_INVALID("BACKUP_INVALID", "File sao lưu không hợp lệ hoặc khác phiên bản"),
    PRINT_UNKNOWN("PRINT_UNKNOWN", "Không rõ kết quả in, hãy kiểm tra giấy"),
    TRANSFER_NOT_CONFIRMED("TRANSFER_NOT_CONFIRMED", "Hãy xác nhận đã nhận đủ tiền chuyển khoản"),
    ORDER_NOT_FOUND("ORDER_NOT_FOUND", "Không tìm thấy đơn hàng"),
    ALREADY_CANCELLED("ALREADY_CANCELLED", "Đơn hàng đã bị hủy trước đó"),
    SHOP_NOT_FOUND("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"),
    PAYMENT_ACCOUNT_MISSING("PAYMENT_ACCOUNT_MISSING", "Chưa cấu hình tài khoản nhận VietQR. Chủ quầy vào Cài đặt → Thanh toán VietQR để thêm tài khoản."),
    PAYMENT_ACCOUNT_INVALID("PAYMENT_ACCOUNT_INVALID", "Tài khoản nhận VietQR chưa đúng. Kiểm tra ngân hàng, số tài khoản và tên chủ tài khoản."),
    CUSTOMER_INFO_INVALID("CUSTOMER_INFO_INVALID", "Số điện thoại khách chưa đúng định dạng."),
    STORAGE_ERROR("STORAGE_ERROR", "Không lưu được dữ liệu trên máy. Hãy thử lại; nếu vẫn lỗi, chụp màn hình này gửi hỗ trợ."),
}

sealed class DomainResult<out T> {
    data class Ok<T>(val value: T) : DomainResult<T>()
    data class Err(val error: DomainError) : DomainResult<Nothing>()
}

fun <T> DomainResult<T>.getOrNull(): T? = (this as? DomainResult.Ok)?.value
fun <T> DomainResult<T>.errorOrNull(): DomainError? = (this as? DomainResult.Err)?.error
