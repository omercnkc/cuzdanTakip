import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { formRequest } from '../../core/interceptors/http-context';
import { Group, GroupRequest, Invitation } from './group.models';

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
}
