import type { NavMediaAsset } from './media';

export interface CharacterCandidate {
  title: string;
  url?: string | null;
}

export function getAvatarAsset({ title, url }: CharacterCandidate): NavMediaAsset {
  const names = new Set([title]);
  if (url) {
    try {
      const target = decodeURIComponent(new URL(url).pathname.split('/').pop() || '').trim();
      if (target) names.add(target);
    } catch {}
  }
  // 常见全名与简称兼容别名
  if (title === '加拉蒂亚') names.add('加拉蒂亚·利里');
  if (title === '奥黛丽') names.add('奥黛丽·格罗夫');
  if (title === '玛德蕾娜') names.add('玛德蕾娜·利里');
  if (title.includes('·')) names.add(title.split('·')[0]);
  return { kind: 'avatars', title, files: [...names].map(name => `${name}头像.png`) };
}
