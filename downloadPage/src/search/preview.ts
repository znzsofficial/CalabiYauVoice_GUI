let activePreview: (() => void) | undefined;

export function claimPreview(stop: () => void): void {
  if (activePreview === stop) return;
  const previous = activePreview;
  activePreview = stop;
  previous?.();
}

export function releasePreview(stop: () => void): void {
  if (activePreview === stop) activePreview = undefined;
}

export type AudioPreviewState = { url: string; playing: boolean; currentTime: number; duration: number };
export const idleAudioPreview: AudioPreviewState = { url: '', playing: false, currentTime: 0, duration: 0 };

export function createAudioPreview(publish: (state: AudioPreviewState) => void) {
  let active: { url: string; player: HTMLAudioElement; detach: () => void; wantPlay: boolean; attempt: number } | undefined;

  function stop(): void {
    releasePreview(stop);
    if (!active) return;
    const { player, detach } = active;
    active = undefined;
    detach();
    player.pause();
    player.removeAttribute('src');
    player.load();
    publish(idleAudioPreview);
  }

  async function toggle(url: string): Promise<void> {
    if (!url) return;
    if (active?.url !== url || active.player.error) {
      stop();
      claimPreview(stop);
      const player = new Audio();
      const events = ['timeupdate', 'durationchange', 'playing', 'pause', 'ended', 'error'];
      const update = (event: Event) => {
        if (active?.player !== player) return;
        if ((event.type === 'ended' && player.ended) || (event.type === 'error' && player.error)) active.wantPlay = false;
        publishActive();
      };
      active = { url, player, wantPlay: false, attempt: 0,
        detach: () => { for (const event of events) player.removeEventListener(event, update); },
      };
      for (const event of events) player.addEventListener(event, update);
      player.preload = 'metadata';
      player.src = url;
      player.load();
    }
    const owner = active;
    const { player } = owner;
    const attempt = ++owner.attempt;
    owner.wantPlay = !owner.wantPlay;
    if (!owner.wantPlay) {
      player.pause();
      publishActive();
      return;
    }
    publishActive();
    try {
      await player.play();
    } catch {
      if (active === owner && owner.attempt === attempt) owner.wantPlay = false;
    }
    if (active === owner && owner.attempt === attempt) publishActive();
  }

  function publishActive(): void {
    if (!active) return;
    const { player, url } = active;
    publish({ url, playing: active.wantPlay, currentTime: player.currentTime || 0,
      duration: Number.isFinite(player.duration) ? player.duration : 0 });
  }

  return { stop, toggle };
}
