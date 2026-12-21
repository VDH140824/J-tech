import { useId, useRef } from "react";
import { useQuery } from "@tanstack/react-query";
import { getSystemAnnouncement } from "../../clients/systemSettingApi";
import "../../pages/admin/AdminSystemSettingsPage.css";

export function SystemAnnouncement() {
  const dialogRef = useRef<HTMLDialogElement>(null);
  const titleId = useId();
  const query = useQuery({
    queryKey: ["system-announcement"],
    queryFn: ({ signal }) => getSystemAnnouncement(signal),
    refetchInterval: 30_000,
    refetchOnWindowFocus: true,
    retry: 1,
  });
  const announcement = query.data;
  if (query.isError || !announcement?.enabled) return null;

  return (
    <section className="system-announcement" aria-label="Thông báo hệ thống">
      <strong className="system-announcement-title">{announcement.title}</strong>
      <button
        type="button"
        aria-haspopup="dialog"
        onClick={() => dialogRef.current?.showModal()}
      >
        Xem chi tiết
      </button>
      <dialog
        ref={dialogRef}
        className="system-announcement-dialog"
        aria-labelledby={titleId}
      >
        <h2 id={titleId}>{announcement.title}</h2>
        <p>{announcement.content}</p>
        <form method="dialog">
          <button type="submit">Đóng</button>
        </form>
      </dialog>
    </section>
  );
}
