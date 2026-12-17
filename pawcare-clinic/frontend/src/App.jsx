import { useEffect, useState } from "react";

const INITIAL_FORM = {
  petName: "",
  ownerName: "",
  kennelType: "SMALL",
  checkInDate: "2026-12-24",
  nights: 2,
};

function formatVnd(amount) {
  return Number(amount || 0).toLocaleString("vi-VN");
}

async function parseResponse(res) {
  const data = await res.json().catch(() => ({}));
  if (!res.ok) {
    throw new Error(data.error || `Request failed (${res.status})`);
  }
  return data;
}

export default function App() {
  const [today, setToday] = useState("...");
  const [stays, setStays] = useState([]);
  const [form, setForm] = useState(INITIAL_FORM);
  const [statusFilter, setStatusFilter] = useState("");
  const [petNameFilter, setPetNameFilter] = useState("");
  const [reportDate, setReportDate] = useState("2026-12-26");
  const [dailyReport, setDailyReport] = useState(null);
  const [banner, setBanner] = useState(null);

  const [rescheduleTarget, setRescheduleTarget] = useState(null);
  const [newCheckInDate, setNewCheckInDate] = useState("");
  const [completeTarget, setCompleteTarget] = useState(null);
  const [loyaltyCode, setLoyaltyCode] = useState("");
  const [historyStay, setHistoryStay] = useState(null);
  const [historyLogs, setHistoryLogs] = useState([]);

  async function fetchStays(petName = petNameFilter, status = statusFilter) {
    try {
      const params = new URLSearchParams();
      if (petName) params.set("petName", petName);
      if (status) params.set("status", status);
      const query = params.toString() ? `?${params.toString()}` : "";
      const data = await parseResponse(await fetch(`/api/stays${query}`));
      setStays(data);
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  async function fetchDailyReport(date = reportDate) {
    try {
      const data = await parseResponse(
        await fetch(`/api/reports/daily?date=${encodeURIComponent(date || "")}`)
      );
      setDailyReport(data);
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  useEffect(() => {
    fetch("/api/health")
      .then((res) => res.json())
      .then((data) => setToday(data.today || "2026-12-20"))
      .catch(() => setBanner({ type: "err", text: "Chưa kết nối được Backend tại cổng 8080." }));
    fetchStays("", "");
  }, []);

  async function refreshAfterMutation() {
    await fetchStays();
    if (dailyReport) {
      await fetchDailyReport(reportDate);
    }
  }

  async function handleCreateStay(e) {
    e.preventDefault();
    try {
      const created = await parseResponse(
        await fetch("/api/stays", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({
            petName: form.petName,
            ownerName: form.ownerName,
            kennelType: form.kennelType,
            checkInDate: form.checkInDate,
            nights: Number(form.nights),
          }),
        })
      );
      setBanner({
        type: "ok",
        text: `Đã tạo đơn #${created.id} cho ${created.petName} (${formatVnd(created.totalPrice)} VND).`,
      });
      setForm(INITIAL_FORM);
      await refreshAfterMutation();
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  async function handleCancelStay(id) {
    try {
      const updated = await parseResponse(
        await fetch(`/api/stays/${id}/cancel`, { method: "POST" })
      );
      setBanner({ type: "ok", text: `Đã huỷ đơn #${updated.id} (${updated.petName}).` });
      if (rescheduleTarget?.id === id) setRescheduleTarget(null);
      if (completeTarget?.id === id) setCompleteTarget(null);
      await refreshAfterMutation();
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  function openReschedule(stay) {
    setCompleteTarget(null);
    setRescheduleTarget(stay);
    setNewCheckInDate(stay.checkInDate);
  }

  async function handleRescheduleSubmit(e) {
    e.preventDefault();
    if (!rescheduleTarget) return;
    try {
      const res = await parseResponse(
        await fetch(`/api/stays/${rescheduleTarget.id}/reschedule`, {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ newDate: newCheckInDate }),
        })
      );
      setBanner({
        type: "ok",
        text: `Đã đổi ngày đơn #${res.stay.id} sang ${res.stay.checkInDate}. Phí đổi lần này: ${formatVnd(res.fee)} VND.`,
      });
      setRescheduleTarget(null);
      setHistoryStay(res.stay);
      setHistoryLogs(res.history || []);
      await refreshAfterMutation();
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  function openComplete(stay) {
    setRescheduleTarget(null);
    setCompleteTarget(stay);
    setLoyaltyCode("");
  }

  async function handleCompleteSubmit(e) {
    e.preventDefault();
    if (!completeTarget) return;
    try {
      const updated = await parseResponse(
        await fetch(`/api/stays/${completeTarget.id}/complete`, {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ loyaltyCode: loyaltyCode.trim() || null }),
        })
      );
      setBanner({
        type: "ok",
        text: `Đã hoàn tất đơn #${updated.id} (${updated.petName}). Giảm giá: ${formatVnd(updated.discount)} VND — Thực thu: ${formatVnd(updated.finalAmount)} VND.`,
      });
      setCompleteTarget(null);
      setLoyaltyCode("");
      await refreshAfterMutation();
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  async function handleViewHistory(stay) {
    try {
      const logs = await parseResponse(await fetch(`/api/stays/${stay.id}/reschedules`));
      setHistoryStay(stay);
      setHistoryLogs(logs);
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  return (
    <div>
      <h1>PawCare - Quản lý lịch lưu trú thú cưng</h1>
      <div className="meta">Ngày hệ thống (TODAY): {today}</div>

      {banner && <div className={`banner ${banner.type}`}>{banner.text}</div>}

      <div className="card">
        <h3>Tạo đơn lưu trú mới</h3>
        <form className="form-grid" onSubmit={handleCreateStay}>
          <input
            placeholder="Tên thú cưng"
            value={form.petName}
            onChange={(e) => setForm({ ...form, petName: e.target.value })}
            required
          />
          <input
            placeholder="Tên chủ nuôi"
            value={form.ownerName}
            onChange={(e) => setForm({ ...form, ownerName: e.target.value })}
            required
          />
          <select
            value={form.kennelType}
            onChange={(e) => setForm({ ...form, kennelType: e.target.value })}
          >
            <option value="SMALL">Chuồng SMALL (200.000/đêm)</option>
            <option value="LARGE">Chuồng LARGE (250.000/đêm)</option>
          </select>
          <input
            type="date"
            value={form.checkInDate}
            onChange={(e) => setForm({ ...form, checkInDate: e.target.value })}
            required
          />
          <input
            type="number"
            min="1"
            max="30"
            value={form.nights}
            onChange={(e) => setForm({ ...form, nights: e.target.value })}
            required
          />
          <button type="submit">Đặt lịch</button>
        </form>
      </div>

      <div className="card">
        <h3>Danh sách đơn lưu trú</h3>
        <div className="filter-row">
          <input
            placeholder="Tìm theo tên thú cưng..."
            value={petNameFilter}
            onChange={(e) => setPetNameFilter(e.target.value)}
          />
          <select value={statusFilter} onChange={(e) => setStatusFilter(e.target.value)}>
            <option value="">Tất cả trạng thái</option>
            <option value="BOOKED">BOOKED</option>
            <option value="CANCELLED">CANCELLED</option>
            <option value="COMPLETED">COMPLETED</option>
          </select>
          <button type="button" onClick={() => fetchStays()}>
            Lọc
          </button>
        </div>

        <table>
          <thead>
            <tr>
              <th>ID</th>
              <th>Thú cưng</th>
              <th>Chủ nuôi</th>
              <th>Chuồng</th>
              <th>Ngày nhận</th>
              <th>Số đêm</th>
              <th>Tổng tiền</th>
              <th>Phí đổi</th>
              <th>Giảm giá</th>
              <th>Thực thu</th>
              <th>Lần đổi</th>
              <th>Trạng thái</th>
              <th>Thao tác</th>
            </tr>
          </thead>
          <tbody>
            {stays.length === 0 ? (
              <tr>
                <td colSpan="13">Không có đơn lưu trú phù hợp.</td>
              </tr>
            ) : (
              stays.map((stay) => (
                <tr key={stay.id}>
                  <td>{stay.id}</td>
                  <td>{stay.petName}</td>
                  <td>{stay.ownerName}</td>
                  <td>{stay.kennelType}</td>
                  <td>{stay.checkInDate}</td>
                  <td>{stay.nights}</td>
                  <td>{formatVnd(stay.totalPrice)}</td>
                  <td>{formatVnd(stay.totalFee || 0)}</td>
                  <td>{formatVnd(stay.discount || 0)}</td>
                  <td>{stay.status === "COMPLETED" ? formatVnd(stay.finalAmount) : "-"}</td>
                  <td>{stay.rescheduleCount || 0}</td>
                  <td>{stay.status}</td>
                  <td>
                    <div className="actions">
                      {stay.status === "BOOKED" && (
                        <>
                          <button type="button" onClick={() => openReschedule(stay)}>
                            Đổi ngày
                          </button>
                          <button type="button" onClick={() => openComplete(stay)}>
                            Hoàn tất
                          </button>
                          <button
                            type="button"
                            className="secondary"
                            onClick={() => handleCancelStay(stay.id)}
                          >
                            Huỷ
                          </button>
                        </>
                      )}
                      <button
                        type="button"
                        className="secondary"
                        onClick={() => handleViewHistory(stay)}
                      >
                        Lịch sử
                      </button>
                    </div>
                  </td>
                </tr>
              ))
            )}
          </tbody>
        </table>
      </div>

      {rescheduleTarget && (
        <div className="card">
          <h3>
            Đổi ngày nhận chuồng — Đơn #{rescheduleTarget.id} ({rescheduleTarget.petName}, ngày hiện
            tại: {rescheduleTarget.checkInDate})
          </h3>
          <form className="filter-row" onSubmit={handleRescheduleSubmit}>
            <input
              type="date"
              value={newCheckInDate}
              onChange={(e) => setNewCheckInDate(e.target.value)}
              required
            />
            <button type="submit">Xác nhận đổi ngày</button>
            <button
              type="button"
              className="secondary"
              onClick={() => setRescheduleTarget(null)}
            >
              Đóng
            </button>
          </form>
        </div>
      )}

      {completeTarget && (
        <div className="card">
          <h3>
            Hoàn tất đơn & Thanh toán — Đơn #{completeTarget.id} ({completeTarget.petName},{" "}
            {completeTarget.nights} đêm, giá gốc {formatVnd(completeTarget.totalPrice)} VND, phí đổi{" "}
            {formatVnd(completeTarget.totalFee || 0)} VND)
          </h3>
          <form className="filter-row" onSubmit={handleCompleteSubmit}>
            <input
              placeholder="Mã ưu đãi (VD: PAW10, để trống nếu không có)"
              value={loyaltyCode}
              onChange={(e) => setLoyaltyCode(e.target.value)}
            />
            <button type="submit">Xác nhận hoàn tất</button>
            <button
              type="button"
              className="secondary"
              onClick={() => setCompleteTarget(null)}
            >
              Đóng
            </button>
          </form>
        </div>
      )}

      {historyStay && (
        <div className="card">
          <h3>
            Lịch sử đổi lịch — Đơn #{historyStay.id} ({historyStay.petName})
          </h3>
          {historyLogs.length === 0 ? (
            <p>Đơn này chưa có lần đổi lịch nào.</p>
          ) : (
            <table>
              <thead>
                <tr>
                  <th>Lần</th>
                  <th>Ngày cũ</th>
                  <th>Ngày mới</th>
                  <th>Số ngày báo trước</th>
                  <th>Phí đổi (VND)</th>
                  <th>Ngày thực hiện</th>
                </tr>
              </thead>
              <tbody>
                {historyLogs.map((log, idx) => (
                  <tr key={log.id || idx}>
                    <td>{idx + 1}</td>
                    <td>{log.oldDate}</td>
                    <td>{log.newDate}</td>
                    <td>{log.daysBefore}</td>
                    <td>{formatVnd(log.fee)}</td>
                    <td>{log.rescheduledAt}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
          <div style={{ marginTop: 10 }}>
            <button type="button" className="secondary" onClick={() => setHistoryStay(null)}>
              Đóng lịch sử
            </button>
          </div>
        </div>
      )}

      <div className="card">
        <h3>Báo cáo công suất và doanh thu theo ngày</h3>
        <div className="filter-row">
          <input type="date" value={reportDate} onChange={(e) => setReportDate(e.target.value)} />
          <button type="button" onClick={() => fetchDailyReport(reportDate)}>
            Xem báo cáo
          </button>
        </div>

        {dailyReport && (
          <div className="report-grid">
            <div className="report-box">
              <h4>Công suất chuồng BOOKED ({dailyReport.date})</h4>
              <p>
                Chuồng <strong>SMALL</strong>: đã dùng{" "}
                <strong>
                  {dailyReport.capacity.small.used}/{dailyReport.capacity.small.max}
                </strong>{" "}
                — còn trống <strong>{dailyReport.capacity.small.available}</strong> chỗ
              </p>
              <p>
                Chuồng <strong>LARGE</strong>: đã dùng{" "}
                <strong>
                  {dailyReport.capacity.large.used}/{dailyReport.capacity.large.max}
                </strong>{" "}
                — còn trống <strong>{dailyReport.capacity.large.available}</strong> chỗ
              </p>
            </div>
            <div className="report-box">
              <h4>Doanh thu đơn COMPLETED ({dailyReport.date})</h4>
              <p>
                Số đơn hoàn tất: <strong>{dailyReport.revenue.completedCount}</strong>
              </p>
              <p>
                Doanh thu gốc: <strong>{formatVnd(dailyReport.revenue.baseRevenue)} VND</strong>
              </p>
              <p>
                Tổng phí đổi lịch:{" "}
                <strong>{formatVnd(dailyReport.revenue.rescheduleFeeRevenue)} VND</strong>
              </p>
              <p>
                Tổng giảm giá: <strong>{formatVnd(dailyReport.revenue.totalDiscount)} VND</strong>
              </p>
              <p>
                Doanh thu thực thu:{" "}
                <strong>{formatVnd(dailyReport.revenue.netRevenue)} VND</strong>
              </p>
            </div>
          </div>
        )}
      </div>
    </div>
  );
}
