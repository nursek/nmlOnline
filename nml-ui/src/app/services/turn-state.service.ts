import { httpResource } from '@angular/common/http';
import { Injectable, computed, effect, inject, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { TurnStatus } from '../models';
import { environment } from '../../environments/environment';
import { AuthService } from './auth.service';
import { InstanceService } from './instance.service';
import { ApiService } from './api.service';

@Injectable({ providedIn: 'root' })
export class TurnStateService {
  private readonly api = inject(ApiService);
  private readonly auth = inject(AuthService);
  private readonly instances = inject(InstanceService);
  private readonly baseUrl = environment.apiBaseUrl;

  private readonly statusRef = httpResource<TurnStatus>(() => {
    if (!this.auth.initialized() || !this.auth.user() || this.instances.selectedId() === null) {
      return undefined;
    }
    return { url: `${this.baseUrl}/turn/status` };
  });

  private readonly ending = signal(false);
  private lastTurn: number | null = null;
  private lastFinished = false;
  private lastInstanceId: number | null = null;

  readonly status = computed(() => (this.statusRef.hasValue() ? this.statusRef.value() : null));
  readonly endingTurn = this.ending.asReadonly();

  constructor() {
    window.setInterval(() => this.reload(), 10_000);
    effect(() => {
      const status = this.status();
      const instanceId = this.instances.selectedId();
      if (this.lastInstanceId !== instanceId) {
        this.lastInstanceId = instanceId;
        this.lastTurn = null;
        this.lastFinished = false;
      }
      if (!status || this.instances.selectedRole() !== 'PLAYER' || !status.autoResolve) {
        return;
      }
      if (this.lastTurn === null) {
        this.lastTurn = status.currentTurn;
        this.lastFinished = status.gameFinished;
        return;
      }
      if (status.currentTurn !== this.lastTurn || (!this.lastFinished && status.gameFinished)) {
        this.lastTurn = status.currentTurn;
        this.lastFinished = status.gameFinished;
        window.location.reload();
        return;
      }
      this.lastFinished = status.gameFinished;
    });
  }

  reload(): void {
    if (this.auth.initialized() && this.auth.user() && this.instances.selectedId() !== null) {
      this.statusRef.reload();
    }
  }

  async endTurn(): Promise<TurnStatus> {
    this.ending.set(true);
    try {
      const status = await firstValueFrom(this.api.endTurn());
      this.statusRef.reload();
      return status;
    } finally {
      this.ending.set(false);
    }
  }
}
