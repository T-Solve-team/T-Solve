import { theme } from './theme';

type Tokens = NonNullable<typeof theme.token>;

function luminance(hex: string): number {
  const channel = (start: number) => {
    const value = parseInt(hex.slice(start, start + 2), 16) / 255;
    return value <= 0.04045 ? value / 12.92 : ((value + 0.055) / 1.055) ** 2.4;
  };
  return 0.2126 * channel(1) + 0.7152 * channel(3) + 0.0722 * channel(5);
}

function contrast(text: string, background: string): number {
  const light = Math.max(luminance(text), luminance(background));
  const dark = Math.min(luminance(text), luminance(background));
  return (light + 0.05) / (dark + 0.05);
}

describe('theme', () => {
  // Guideline 07 §2: WCAG AA for normal text.
  it.each<[keyof Tokens, keyof Tokens]>([
    ['colorText', 'colorBgContainer'],
    ['colorTextSecondary', 'colorBgContainer'],
    ['colorTextSecondary', 'colorPrimaryBg'],
    ['colorTextDescription', 'colorBgContainer'],
    ['colorTextDescription', 'colorFillAlter'],
    ['colorTextDescription', 'colorPrimaryBg'],
    ['colorText', 'colorWarning'],
    ['colorTextSecondary', 'colorFillAlter'],
    ['colorTextPlaceholder', 'colorBgContainer'],
    ['colorPrimary', 'colorBgContainer'],
    ['colorSuccessText', 'colorBgContainer'],
    ['colorErrorText', 'colorBgContainer'],
    ['colorPrimary', 'colorPrimaryBg'],
    ['colorLinkHover', 'colorBgContainer'],
    ['colorTextLightSolid', 'colorPrimary'],
    ['colorTextLightSolid', 'colorPrimaryHover'],
    ['colorError', 'colorBgContainer'],
    ['colorTextLightSolid', 'colorErrorHover'],
    ['colorErrorText', 'colorErrorBg'],
    ['colorSuccessText', 'colorSuccessBg'],
    ['colorWarningText', 'colorWarningBg'],
  ])('keeps %s readable on %s', (text, background) => {
    const token = theme.token ?? {};
    expect(contrast(String(token[text]), String(token[background]))).toBeGreaterThanOrEqual(4.5);
  });

  it('KAN-671 keeps a toast and a closed tab readable', () => {
    const { Message, Tabs } = theme.components ?? {};
    for (const [text, background] of [
      [Message?.colorText, Message?.contentBg],
      [Message?.colorTextHeading, Message?.contentBg],
      [Tabs?.itemColor, Tabs?.cardBg],
    ]) {
      expect(contrast(String(text), String(background))).toBeGreaterThanOrEqual(4.5);
    }
  });
});
