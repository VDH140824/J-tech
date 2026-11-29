import type { ReactNode } from "react";
import { Outlet } from "react-router-dom";
import { MainSidebar } from "../components/layout/MainSidebar";
import { MainTopbar } from "../components/layout/MainTopbar";
import "./AdminLayout.css";

interface ModeratorLayoutProps {
  children?: ReactNode;
  activeTab?: string;
  onSelectTab?: (tab: string) => void;
  title?: string;
  breadcrumb?: string;
}

/**
 * ModeratorLayout serves as the standard, reusable template layout for ALL moderator pages.
 * Shares the same CSS as AdminLayout for consistent appearance.
 */
export function ModeratorLayout(props: ModeratorLayoutProps) {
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
