import { Component, inject } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { EmptyState } from '../../shared/components/empty-state/empty-state';

/** Henüz yapılmamış menü öğeleri için geçici sayfa. Rota verisindeki `phase` gösterilir. */
@Component({
  selector: 'app-coming-soon',
  imports: [EmptyState],
  template: `
    <div class="card">
      <app-empty-state icon="bi-cone-striped" [title]="title + ' yakında'"
                       [description]="'Bu ekran Faz ' + phase + ' kapsamında geliştirilecek.'" />
    </div>
  `,
})
export class ComingSoon {
  private readonly route = inject(ActivatedRoute);
  protected readonly title = (this.route.snapshot.title ?? 'Bu sayfa') as string;
  protected readonly phase = this.route.snapshot.data['phase'] as number;
}
