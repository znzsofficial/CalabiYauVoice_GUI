import type { NavMediaAsset } from './media';

export interface CharacterCandidate {
  title: string;
  url?: string | null;
}

const AVATAR_FILE_OVERRIDES: Readonly<Partial<Record<string, string>>> = {
  宣传车: '宣传车头像像素.png',
  官博娘: '官博娘头像.jpg',
  卡璐酱: '卡璐酱头像.jpg'
};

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
  const files = [...names].map(name => `${name}头像.png`);
  const override = Object.hasOwn(AVATAR_FILE_OVERRIDES, title) ? AVATAR_FILE_OVERRIDES[title] : undefined;
  if (override) files.unshift(override);
  return { kind: 'avatars', title, files };
}
