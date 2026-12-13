import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { formRequest, SKIP_ERROR_TOAST } from '../../core/interceptors/http-context';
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
}
