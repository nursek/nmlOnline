import type { Sector } from './sector.model';

export interface Board {
  id: number;
  name: string;
  mapImageUrl: string | null;
  svgOverlayUrl: string | null;
  presetKey?: string | null;
  autoResolve?: boolean;
  sectors: { [key: number]: Sector };
}
