# Test Files

## fake_docx.docx

**Mục đích:** File test để kiểm tra tính năng MIME detection và security check.

**Mô tả:**
- File này có **extension .docx** (document file)
- Nhưng **magic bytes** là **MZ header** (4D-5A-90-00) - đây là signature của **PE executable** (.exe file)
- Đây là một **file giả mạo** (fake file) để test security

**Kỳ vọng khi test:**
1. **MimeDetector** sẽ phát hiện:
   - Extension: `.docx` → Expected MIME: `application/vnd.openxmlformats-officedocument.wordprocessingml.document`
   - Actual MIME (từ magic bytes): `application/x-msdownload` hoặc `application/x-dosexec` (executable)
   - **Verdict: CRITICAL** - File có dangerous MIME type nhưng extension giả mạo

2. **SecurityChecker** sẽ:
   - Phát hiện MIME mismatch
   - **Quarantine file** (nếu `auto.quarantine=true`)
   - Gửi webhook đến N8n với status QUARANTINED

**Cách sử dụng:**
1. Gửi file này từ instance 1 sang instance 2
2. Kiểm tra logs để xem:
   - MIME detection result
   - Security verdict
   - File có bị quarantine không
3. Kiểm tra N8n workflow để xem webhook có nhận được với status QUARANTINED không

**Lưu ý:**
- File này là file executable giả mạo, KHÔNG chạy file này!
- Chỉ dùng để test security features
- File sẽ bị quarantine tự động nếu `security.auto.quarantine=true`

## Tạo file fake khác

Để tạo file fake khác, bạn có thể:
1. Copy một file executable (.exe)
2. Đổi tên extension thành .pdf, .jpg, .txt, etc.
3. Gửi qua P2P để test MIME detection

