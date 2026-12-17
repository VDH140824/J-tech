import { useEffect, useState } from "react";
import { getAdminDashboardStats } from "../../clients/adminApi";
import type { AdminDashboardStatsResponse } from "../../types/admin";

export function AdminDashboardTab() {
  const [stats, setStats] = useState<AdminDashboardStatsResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const fetchStats = async () => {
    try {
      setLoading(true);
      setError(null);
      const data = await getAdminDashboardStats();
      setStats(data);
    } catch (err: any) {
      setError(
        err?.response?.data?.message ||
          "Không thể tải dữ liệu thống kê hệ thống.",
      );
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    fetchStats();
  }, []);

  if (loading) {
    return (
      <div className="admin-page-container">
        <div className="admin-table-loading">
          <div className="admin-spinner" />
          <p>Đang tải dữ liệu sơ đồ & thống kê hệ thống...</p>
        </div>
      </div>
    );
  }

  if (error) {
    return (
      <div className="admin-page-container">
        <div className="admin-alert-banner error">
          <span>⚠️ {error}</span>
          <button
            type="button"
            onClick={fetchStats}
            className="admin-retry-btn"
          >
            Thử lại
          </button>
        </div>
      </div>
    );
  }

  const maxGrowthValue = Math.max(
    ...(stats?.userGrowthStats.map((g) => g.value) || [1]),
    1,
  );

  return (
    <div className="admin-page-container">
      {/* 1. Header */}
      <div className="admin-page-header">
        <div className="admin-header-titles">
          <h2 className="admin-main-title">Sơ đồ & Thống kê sinh thái</h2>
          <p className="admin-main-subtitle">
            Tổng quan dữ liệu người dùng, biểu đồ tăng trưởng và trạng thái hệ
            thống J-Tech.
          </p>
        </div>
        <button
          type="button"
          onClick={fetchStats}
          className="admin-btn-refresh-clean"
          title="Cập nhật dữ liệu mới nhất"
        >
          <span className="btn-icon">🔄</span>
          <span>Tải lại dữ liệu</span>
        </button>
      </div>

      {/* 2. KPI Summary Cards Grid */}
      <div className="admin-kpi-grid">
        {/* Card 1: Tổng người dùng */}
        <div className="admin-kpi-card-clean kpi-pink">
          <div className="kpi-icon-bubble bubble-pink">👥</div>
          <div className="kpi-info-group">
            <span className="kpi-title-label">Tổng người dùng</span>
            <span className="kpi-number-val">
              {stats?.totalUsers.toLocaleString()}
            </span>
            <div className="kpi-sub-pills">
              <span className="pill-mini pill-mini-success">
                ● {stats?.activeUsers} Hoạt động
              </span>
              <span className="pill-mini pill-mini-danger">
                ● {stats?.rejectedUsers} Bị từ chối
              </span>
            </div>
          </div>
        </div>

        {/* Card 2: Tài khoản hoạt động */}
        <div className="admin-kpi-card-clean kpi-green">
          <div className="kpi-icon-bubble bubble-green">✅</div>
          <div className="kpi-info-group">
            <span className="kpi-title-label">Đang hoạt động</span>
            <span className="kpi-number-val">
              {stats?.activeUsers.toLocaleString()}
            </span>
            <div className="kpi-sub-pills">
              <span className="pill-mini pill-mini-success">
                Sẵn sàng truy cập
              </span>
            </div>
          </div>
        </div>

        {/* Card 3: Tài khoản bị hạn chế */}
        <div className="admin-kpi-card-clean kpi-red">
          <div className="kpi-icon-bubble bubble-red">🔒</div>
          <div className="kpi-info-group">
            <span className="kpi-title-label">Tài khoản bị hạn chế</span>
            <span className="kpi-number-val">
              {(
                (stats?.lockedUsers || 0) + (stats?.rejectedUsers || 0)
              ).toLocaleString()}
            </span>
            <div className="kpi-sub-pills">
              <span className="pill-mini pill-mini-warning">
                Khóa: {stats?.lockedUsers}
              </span>
              <span className="pill-mini pill-mini-danger">
                Từ chối: {stats?.rejectedUsers}
              </span>
            </div>
          </div>
        </div>

        {/* Card 4: Tài khoản chưa kích hoạt */}
        <div className="admin-kpi-card-clean kpi-amber">
          <div className="kpi-icon-bubble bubble-amber">⏳</div>
          <div className="kpi-info-group">
            <span className="kpi-title-label">Chờ duyệt</span>
            <span className="kpi-number-val">
              {stats?.pendingUsers.toLocaleString()}
            </span>
            <div className="kpi-sub-pills">
              <span className="pill-mini pill-mini-info">Cần theo dõi</span>
            </div>
          </div>
        </div>
      </div>

      <div className="admin-chart-card gemini-usage-card">
        <div className="chart-card-header">
          <div className="chart-title-group">
            <h3 className="chart-title">Thống kê sử dụng Gemini</h3>
            <span className="chart-subtitle">
              Token cộng dồn từ AI Reading và AI Speaking; rate limit là số phản
              hồi HTTP 429 J-Tech ghi nhận.
            </span>
          </div>
        </div>
        <div className="gemini-usage-grid">
          <div className="gemini-usage-metric">
            <span className="gemini-usage-label">Tổng token đã sử dụng</span>
            <strong className="gemini-usage-value">
              {(stats?.geminiTotalTokens ?? 0).toLocaleString()}
            </strong>
            <span className="gemini-usage-detail">
              Input {(stats?.geminiInputTokens ?? 0).toLocaleString()} · Output{" "}
              {(stats?.geminiOutputTokens ?? 0).toLocaleString()}
            </span>
          </div>
          <div className="gemini-usage-metric">
            <span className="gemini-usage-label">Rate limit (HTTP 429)</span>
            <strong className="gemini-usage-value">
              {(stats?.geminiRateLimitEvents ?? 0).toLocaleString()}
            </strong>
            <span className="gemini-usage-detail">
              {(stats?.geminiRateLimitEventsLast30Days ?? 0).toLocaleString()}{" "}
              lần trong 30 ngày qua
            </span>
          </div>
        </div>
        <p className="gemini-usage-note">
          Số lần HTTP 429 chỉ được theo dõi từ khi áp dụng migration; đây không
          phải quota RPM/TPM hoặc quota còn lại của Google.
        </p>
      </div>

      {/* 3. Bar Chart Card: Tăng trưởng người dùng */}
      <div className="admin-chart-card">
        <div className="chart-card-header">
          <div className="chart-title-group">
            <h3 className="chart-title">📈 Biểu đồ tăng trưởng người dùng</h3>
            <span className="chart-subtitle">
              Số tài khoản mới theo tháng, từ tháng có tài khoản đầu tiên
            </span>
          </div>
          <span className="chart-realtime-badge">Dữ liệu tại lần tải gần nhất</span>
        </div>

        {stats?.userGrowthStats.length === 0 && <p role="status">Chưa có dữ liệu tài khoản để thống kê.</p>}
        <div className="admin-barchart-container" style={{ overflowX: "auto" }}>
          {stats?.userGrowthStats.map((item) => {
            const heightPercent = Math.round(
              (item.value / maxGrowthValue) * 100,
            );
            return (
              <div key={item.label} className="barchart-column" style={{ minWidth: 80 }}>
                <span className="barchart-tooltip">{item.value}</span>
                <div className="barchart-track">
                  <div
                    className="barchart-fill"
                    style={{ height: `${heightPercent}%` }}
                  />
                </div>
                <span className="barchart-label">{item.label}</span>
              </div>
            );
          })}
        </div>
      </div>

      {/* 4. Status Breakdown Grid */}
      <div className="admin-chart-card">
        <div className="chart-card-header">
          <div className="chart-title-group">
            <h3 className="chart-title">
              🛡️ Phân bổ trạng thái tài khoản hệ thống
            </h3>
            <span className="chart-subtitle">
              Chi tiết mức độ phân bổ quyền & an toàn tài khoản
            </span>
          </div>
        </div>

        <div className="admin-status-boxes-grid">
          <div className="status-metric-box box-active">
            <div className="box-indicator-dot dot-green" />
            <div className="box-metric-info">
              <span className="box-label">Đang hoạt động</span>
              <span className="box-number">{stats?.activeUsers}</span>
            </div>
          </div>

          <div className="status-metric-box box-inactive">
            <div className="box-indicator-dot dot-amber" />
            <div className="box-metric-info">
              <span className="box-label">Chờ duyệt</span>
              <span className="box-number">{stats?.pendingUsers}</span>
            </div>
          </div>

          <div className="status-metric-box box-locked">
            <div className="box-indicator-dot dot-orange" />
            <div className="box-metric-info">
              <span className="box-label">Tạm khóa</span>
              <span className="box-number">{stats?.lockedUsers}</span>
            </div>
          </div>

          <div className="status-metric-box box-banned">
            <div className="box-indicator-dot dot-red" />
            <div className="box-metric-info">
              <span className="box-label">Bị từ chối</span>
              <span className="box-number">{stats?.rejectedUsers}</span>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}
