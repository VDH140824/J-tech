import { Fragment, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Link } from "react-router-dom";
import { apiClient } from "../../services/api";
import "../feedback/FeedbackPage.css";
import "./CoinHistoryPage.css";
type Entry={id:number;direction:string;amount:number;balance_after:number;source_type:string;source_ref_id:number|null;description:string|null;award_key:string|null;created_at:string};
const sources:Record<string,string>={TEST:"Bài kiểm tra",PRACTICE:"Luyện tập",GAME:"Trò chơi",STORE:"Đổi vật phẩm",STREAK:"Chuỗi học tập",ADMIN:"Điều chỉnh",OTHER:"Khác"};
function sourceName(entry:Entry){return entry.source_type==="PRACTICE"&&entry.award_key?.startsWith("SPEAKING:")?"Luyện nói":sources[entry.source_type]||entry.source_type;}
export function CoinHistoryPage(){
 const [page,setPage]=useState(0);const [selected,setSelected]=useState<number|null>(null);
 const list=useQuery({queryKey:["coin-history",page],queryFn:async()=>(await apiClient.get<{balance:number;content:Entry[];totalElements:number}>("/coins",{params:{page,size:10}})).data});
 const detail=useQuery({queryKey:["coin-detail",selected],enabled:selected!==null,queryFn:async()=>(await apiClient.get<Entry>(`/coins/${selected}`)).data});
 return <section className="feedback-page coin-history-page"><Link className="coin-history-back-link" to="/store">← Cửa hàng</Link><h1>Lịch sử xu</h1>
 {list.isLoading&&<p>Đang tải lịch sử…</p>}
 {list.isError?<div className="feedback-error" role="alert">Không tải được lịch sử xu. <button onClick={()=>list.refetch()}>Thử lại</button></div>:list.data&&<div className="feedback-card"><h2>Số dư: {list.data.balance.toLocaleString("vi-VN")} xu</h2>
 {!list.data.content.length?<p>Chưa có giao dịch.</p>:<table><thead><tr><th>Thời gian</th><th>Nguồn / Mục đích</th><th>Số xu</th><th/></tr></thead><tbody>{list.data.content.map(e=>{
   const isSelected=selected===e.id;
   return <Fragment key={e.id}><tr><td>{new Date(e.created_at).toLocaleString("vi-VN")}</td><td>{e.description||sourceName(e)}</td><td>{e.direction==="SPEND"?"−":"+"}{e.amount.toLocaleString("vi-VN")}</td><td><button aria-expanded={isSelected} onClick={()=>setSelected(isSelected?null:e.id)}>{isSelected?"Thu gọn":"Chi tiết"}</button></td></tr>
   {isSelected&&<tr className="coin-detail-row"><td colSpan={4}><section className="coin-detail-panel" aria-label={`Chi tiết giao dịch ${e.id}`}>
     {detail.isLoading&&<p role="status">Đang tải chi tiết…</p>}
     {detail.isError&&<p className="feedback-error" role="alert">Không thể xem giao dịch. <button onClick={()=>detail.refetch()}>Thử lại</button></p>}
     {detail.data&&<div className="coin-detail-grid"><div><span>Loại giao dịch</span><strong>{detail.data.direction==="SPEND"?"Chi xu":"Nhận xu"}</strong></div><div><span>Số xu</span><strong>{detail.data.direction==="SPEND"?"−":"+"}{detail.data.amount.toLocaleString("vi-VN")} xu</strong></div><div><span>Số dư sau giao dịch</span><strong>{detail.data.balance_after.toLocaleString("vi-VN")} xu</strong></div><div><span>Thời gian</span><strong>{new Date(detail.data.created_at).toLocaleString("vi-VN")}</strong></div><div><span>Nguồn / Tham chiếu</span><strong>{sourceName(detail.data)} {detail.data.source_ref_id??"—"}</strong></div>{detail.data.description&&<div><span>Mô tả</span><strong>{detail.data.description}</strong></div>}</div>}
   </section></td></tr>}</Fragment>;
 })}</tbody></table>}
 <div className="feedback-actions"><button disabled={!page} onClick={()=>setPage(page-1)}>Trước</button><span>Trang {page+1}</span><button disabled={(page+1)*10>=list.data.totalElements} onClick={()=>setPage(page+1)}>Sau</button></div></div>}
 </section>;
}
