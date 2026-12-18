import { derived } from 'svelte/store';
import { english } from './locale';

export const transfer = derived(english, en => ({
  downloading(done: number, total: number, failed: number) {
    const progress = en ? `Downloading ${done}/${total}` : `正在下载 ${done}/${total}`;
    return failed ? progress + (en ? `. Failed: ${failed}` : `，失败 ${failed}`) : progress;
  },
  packed(done: number, failed: number) {
    const summary = en ? `Files packed: ${done}` : `已打包 ${done} 个文件`;
    return failed ? summary + (en ? `. Failed: ${failed}` : `，${failed} 项未能打包`) : summary;
  }
}));
