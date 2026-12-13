import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { formRequest, SKIP_ERROR_TOAST } from '../../core/interceptors/http-context';
import { PieChartData, SeriesChartData } from '../../shared/charts/chart.models';
import { PageResponse } from '../../shared/models/page-response.model';
import {
  Group,
  GroupExpense,
  GroupExpenseRequest,
  GroupExpenseSummary,
  GroupRequest,
  Invitation,
  Member,
  MemberBalance,
  Settlement,
  SettlementRequest,
  Transfer,
} from './group.models';

/** Rapor uçlarının isteğe bağlı aralığı: ikisi de yoksa tüm geçmiş. */
export interface DateRangeParams {
  startDate: string | null;
  endDate: string | null;
}

function rangeParams({ startDate, endDate }: DateRangeParams): HttpParams {
  let params = new HttpParams();
  if (startDate && endDate) {
    params = params.set('startDate', startDate).set('endDate', endDate);
  }
  return params;
}

const GROUPS = `${environment.apiUrl}/groups`;
const INVITATIONS = `${environment.apiUrl}/invitations`;

/** group-service /api/groups ve /api/invitations (gateway üzerinden). */
@Injectable({ providedIn: 'root' })
export class GroupsService {
  private readonly http = inject(HttpClient);

  /** Aktif üyesi olduğum gruplar ve her birinde bakiyem; önce aktifler (en yeni üstte), arşivliler sonda. */
  myGroups(): Observable<Group[]> {
    return this.http.get<Group[]>(GROUPS);
  }

  /** Oluşturan OWNER olur; yanıtta davet kodu dolu gelir. */
  create(request: GroupRequest): Observable<Group> {
    return this.http.post<Group>(GROUPS, request, { context: formRequest() });
  }

  /** Büyük/küçük harf duyarsız. 404 INVITE_CODE_INVALID, 409 GROUP_ARCHIVED / GROUP_ALREADY_MEMBER. */
  join(inviteCode: string): Observable<Group> {
    return this.http.post<Group>(`${GROUPS}/join`, { inviteCode }, { context: formRequest() });
  }

  /** Süresi dolmamış bekleyen davetlerim, en yeni üstte. */
  myInvitations(): Observable<Invitation[]> {
    return this.http.get<Invitation[]>(`${INVITATIONS}/me`);
  }

  /** Gruba üye olunur; yanıt grubun kendisi. 410 INVITATION_EXPIRED, 409 INVITATION_NOT_PENDING. */
  acceptInvitation(id: number): Observable<Group> {
    return this.http.post<Group>(`${INVITATIONS}/${id}/accept`, null);
  }

  rejectInvitation(id: number): Observable<void> {
    return this.http.post<void>(`${INVITATIONS}/${id}/reject`, null);
  }

  // ---------- grup detayı (5.16) ----------

  /** Üyeler görür; 403 GROUP_NOT_MEMBER, 404 GROUP_NOT_FOUND. Hata sayfada gösterilir (toast yok). */
  detail(groupId: number): Observable<Group> {
    return this.http.get<Group>(`${GROUPS}/${groupId}`, { context: new HttpContext().set(SKIP_ERROR_TOAST, true) });
  }

  /** Aktif üyeler ve gruptaki bakiyeleri. */
  members(groupId: number): Observable<Member[]> {
    return this.http.get<Member[]>(`${GROUPS}/${groupId}/members`);
  }

  /** Filtreler (paidBy, participantId, category, startDate, endDate, minAmount, maxAmount, q) + page/size/sort. */
  expenses(groupId: number, params: HttpParams): Observable<PageResponse<GroupExpenseSummary>> {
    return this.http.get<PageResponse<GroupExpenseSummary>>(`${GROUPS}/${groupId}/expenses`, { params });
  }

  expense(groupId: number, expenseId: number): Observable<GroupExpense> {
    return this.http.get<GroupExpense>(`${GROUPS}/${groupId}/expenses/${expenseId}`);
  }

  /** 422 SPLIT_* (paylar tutmuyor vb.), 422 GROUP_EXPENSE_USER_NOT_MEMBER. */
  createExpense(groupId: number, request: GroupExpenseRequest): Observable<GroupExpense> {
    return this.http.post<GroupExpense>(`${GROUPS}/${groupId}/expenses`, request, { context: formRequest() });
  }

  /** Yalnızca ekleyen ya da OWNER (403 GROUP_EXPENSE_EDIT_FORBIDDEN); paylar yeniden hesaplanır. */
  updateExpense(groupId: number, expenseId: number, request: GroupExpenseRequest): Observable<GroupExpense> {
    return this.http.put<GroupExpense>(`${GROUPS}/${groupId}/expenses/${expenseId}`, request, { context: formRequest() });
  }

  deleteExpense(groupId: number, expenseId: number): Observable<void> {
    return this.http.delete<void>(`${GROUPS}/${groupId}/expenses/${expenseId}`);
  }
  // ---------- bakiyeler ve ödemeler (5.17) ----------

  /** Her üyenin net bakiyesi (ayrılmış ama bakiyesi olanlar dahil); en büyük alacaklı önce. */
  balances(groupId: number): Observable<MemberBalance[]> {
    return this.http.get<MemberBalance[]>(`${GROUPS}/${groupId}/balances`);
  }

  /** "Kim kime ne kadar ödemeli" (en fazla n − 1 ödeme); herkes ödeşmişse boş. */
  transfers(groupId: number): Observable<Transfer[]> {
    return this.http.get<Transfer[]>(`${GROUPS}/${groupId}/balances/simplified`);
  }

  /** status (PENDING|CONFIRMED|REJECTED) + page/size/sort (createdAt|amount). */
  settlements(groupId: number, params: HttpParams): Observable<PageResponse<Settlement>> {
    return this.http.get<PageResponse<Settlement>>(`${GROUPS}/${groupId}/settlements`, { params });
  }

  /** "Ödedim": 422 SETTLEMENT_EXCEEDS_DEBT / NOT_DEBTOR / RECIPIENT_NOT_CREDITOR. Onaylanana kadar bakiye değişmez. */
  createSettlement(groupId: number, request: SettlementRequest): Observable<Settlement> {
    return this.http.post<Settlement>(`${GROUPS}/${groupId}/settlements`, request, { context: formRequest() });
  }

  /** Yalnızca alacaklı (403 SETTLEMENT_RESPOND_FORBIDDEN); yanıtlanmışsa 409 SETTLEMENT_NOT_PENDING. */
  confirmSettlement(groupId: number, settlementId: number): Observable<Settlement> {
    return this.http.post<Settlement>(`${GROUPS}/${groupId}/settlements/${settlementId}/confirm`, null);
  }

  rejectSettlement(groupId: number, settlementId: number): Observable<Settlement> {
    return this.http.post<Settlement>(`${GROUPS}/${groupId}/settlements/${settlementId}/reject`, null);
  }
  // ---------- yönetim, üyeler ve davetler (5.18) ----------

  /** Yalnızca OWNER: ad ve açıklama. */
  update(groupId: number, request: GroupRequest): Observable<Group> {
    return this.http.put<Group>(`${GROUPS}/${groupId}`, request, { context: formRequest() });
  }

  /** Yalnızca OWNER: 422 GROUP_BALANCE_NOT_ZERO (bakiyesi olan üye) / GROUP_PENDING_SETTLEMENTS. */
  archive(groupId: number): Observable<void> {
    return this.http.delete<void>(`${GROUPS}/${groupId}`);
  }

  /** Yanıt isteği yapanın gözünden: artık MEMBER (inviteCode null). */
  transferOwnership(groupId: number, newOwnerId: number): Observable<Group> {
    return this.http.patch<Group>(`${GROUPS}/${groupId}/owner`, { newOwnerId });
  }

  /** Eski kod hemen geçersiz olur. */
  regenerateInviteCode(groupId: number): Observable<{ inviteCode: string }> {
    return this.http.post<{ inviteCode: string }>(`${GROUPS}/${groupId}/invite-code/regenerate`, null);
  }

  /** Bakiyesi 0 ve bekleyen ödemesi olmayan üye; kendini çıkaramaz. */
  removeMember(groupId: number, userId: number): Observable<void> {
    return this.http.delete<void>(`${GROUPS}/${groupId}/members/${userId}`);
  }

  /** OWNER önce sahipliği devretmeli (422 GROUP_OWNER_MUST_TRANSFER). */
  leave(groupId: number): Observable<void> {
    return this.http.post<void>(`${GROUPS}/${groupId}/leave`, null);
  }

  /** Yalnızca OWNER: 409 GROUP_ALREADY_MEMBER / INVITATION_ALREADY_PENDING. */
  invite(groupId: number, email: string): Observable<Invitation> {
    return this.http.post<Invitation>(`${GROUPS}/${groupId}/invitations`, { email }, { context: formRequest() });
  }

  /** Yalnızca OWNER: grubun bekleyen davetleri. */
  groupInvitations(groupId: number): Observable<Invitation[]> {
    return this.http.get<Invitation[]>(`${GROUPS}/${groupId}/invitations`);
  }

  cancelInvitation(groupId: number, invitationId: number): Observable<void> {
    return this.http.delete<void>(`${GROUPS}/${groupId}/invitations/${invitationId}`);
  }

  // ---------- grup grafikleri (5.18) ----------

  /** Tarih aralığı verilmezse grubun tüm geçmişi. */
  categoryDistribution(groupId: number, range: DateRangeParams): Observable<PieChartData> {
    return this.http.get<PieChartData>(`${GROUPS}/${groupId}/reports/category-distribution`, { params: rangeParams(range) });
  }

  /** categories = üye adları; seriler "Ödediği" ve "Payı". */
  memberContribution(groupId: number, range: DateRangeParams): Observable<SeriesChartData> {
    return this.http.get<SeriesChartData>(`${GROUPS}/${groupId}/reports/member-contribution`, { params: rangeParams(range) });
  }

  monthlyTrend(groupId: number, months: number): Observable<SeriesChartData> {
    return this.http.get<SeriesChartData>(`${GROUPS}/${groupId}/reports/monthly-trend`, { params: { months } });
  }
}
