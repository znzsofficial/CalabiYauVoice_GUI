<script lang="ts">
  import { choose, english, language, t } from './locale';

  const originalTitle = document.title;
  $effect(() => {
    document.documentElement.lang = $english ? 'en' : 'zh-CN';
    document.title = $english
      ? location.pathname.startsWith('/nav') ? 'Strinova Wiki directory'
      : location.pathname.startsWith('/search') ? 'Strinova asset search'
      : 'Strinova Wiki Helper'
      : originalTitle;
  });
</script>

<label class="language-picker" title={$t('language')}>
  <iconify-icon icon="lucide:languages" aria-hidden="true"></iconify-icon>
  <span aria-hidden="true">{$english ? 'EN' : '中'}</span>
  <select aria-label={$t('language')} value={$language} onchange={event => choose(event.currentTarget.value)}>
    <option value="system">{$t('system')}</option>
    <option value="zh">简体中文</option>
    <option value="en">English</option>
  </select>
</label>

<style>
  .language-picker {
    display: inline-flex;
    flex: 0 0 auto;
    align-items: center;
    justify-content: center;
    position: relative;
    gap: 4px;
    min-width: 44px;
    min-height: 44px;
    border-radius: 12px;
    font-size: 13px;
    font-weight: 600;
  }
  .language-picker:focus-within { outline: 2px solid currentColor; }
  .language-picker:hover { background: color-mix(in srgb, currentColor 8%, transparent); }
  iconify-icon { font-size: 18px; }
  select { position: absolute; inset: 0; width: 100%; height: 100%; opacity: 0; cursor: pointer; }
  @media (max-width: 480px) { span { display: none; } }
</style>
