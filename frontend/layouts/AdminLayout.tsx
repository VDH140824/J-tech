import type { ReactNode } from "react";
import { Outlet } from "react-router-dom";
import { MainSidebar } from "../components/layout/MainSidebar";
import { MainTopbar } from "../components/layout/MainTopbar";
import "./AdminLayout.css";

interface AdminLayoutProps {
  children?: ReactNode;
  activeTab?: string;
  onSelectTab?: (tab: string) => void;
  title?: string;
  breadcrumb?: string;
}

/**
 * AdminLayout serves as the standard, reusable template layout for ALL admin pages
 * now and into the future.
 */
export function AdminLayout(props: AdminLayoutProps) {
  // Giao diện mới: dùng chung thanh bên + thanh trên cùng với Trang chủ (MainSidebar / MainTopbar).
  // Thanh bên tự mở đúng mục theo đường dẫn, nên activeTab / onSelectTab / title / breadcrumb không còn dùng.
  return (
    <div className="admin-dekiru-layout">
      <MainSidebar onOpenFeedback={() => {}} />
      <div className="admin-dekiru-workspace">
        <MainTopbar />
        <main className="admin-dekiru-page-body">{props.children ?? <Outlet />}</main>
      </div>
    </div>
  );
}
