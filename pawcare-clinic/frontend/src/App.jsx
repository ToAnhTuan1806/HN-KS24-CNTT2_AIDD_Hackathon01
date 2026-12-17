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
  const [banner, setBanner] = useState(null);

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

  useEffect(() => {
    fetch("/api/health")
      .then((res) => res.json())
      .then((data) => setToday(data.today || "2026-12-20"))
      .catch(() => setBanner({ type: "err", text: "Chưa kết nối được Backend tại cổng 8080." }));
    fetchStays("", "");
  }, []);

  function notifyNotConnected(featureName) {
    setBanner({
      type: "err",
      text: `Chức năng "${featureName}" chưa được cài đặt và ghép nối API.`,
    });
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
      await fetchStays();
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
      await fetchStays();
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
              <th>Số lần đổi</th>
              <th>Trạng thái</th>
              <th>Thao tác</th>
            </tr>
          </thead>
          <tbody>
            {stays.length === 0 ? (
              <tr>
                <td colSpan="11">Không có đơn lưu trú phù hợp.</td>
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
                  <td>{stay.rescheduleCount || 0}</td>
                  <td>{stay.status}</td>
                  <td>
                    {stay.status === "BOOKED" ? (
                      <button
                        type="button"
                        className="secondary"
                        onClick={() => handleCancelStay(stay.id)}
                      >
                        Huỷ
                      </button>
                    ) : (
                      "-"
                    )}
                  </td>
                </tr>
              ))
            )}
          </tbody>
        </table>
      </div>

      <div className="card">
        <h3>Báo cáo công suất và doanh thu theo ngày</h3>
        <div className="filter-row">
          <input type="date" value={reportDate} onChange={(e) => setReportDate(e.target.value)} />
          <button type="button" onClick={() => notifyNotConnected("Báo cáo ngày")}>
            Xem báo cáo
          </button>
        </div>
      </div>
    </div>
  );
}
