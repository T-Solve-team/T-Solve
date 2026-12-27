import type { ThemeConfig } from 'antd';

/**
 * Ant Design theme = the "Service manual" style at working density (platform-console C17, FE-48; guideline 07 §2).
 * The only place colours, fonts and shadows are defined. antd exposes every token as a CSS variable
 * (e.g. var(--ant-color-primary)) for CSS Modules.
 * Every text colour keeps a contrast of at least 4.5 : 1 on the backgrounds it is used on (WCAG AA, 24/12).
 * Disabled and hover backgrounds stay antd defaults (decision FE-02).
 */
const INK = '#0E1630';
const PRIMARY = '#2F4FE0';
const PRIMARY_HOVER = '#1F37B0';
const PRIMARY_BG = '#E6EBFF';
const TEXT_SECONDARY = '#3C4566';
const TEXT_LABEL = '#5D6585';
const PLATE = '#F4F6FD';
const RULE = '#C9CFE3';

export const theme: ThemeConfig = {
  token: {
    // Colour styles
    colorPrimary: PRIMARY, // brand/primary
    colorPrimaryHover: PRIMARY_HOVER, // brand/primary-hover
    colorLinkHover: PRIMARY_HOVER,
    colorPrimaryBorder: PRIMARY, // the keyboard focus outline
    colorPrimaryBg: PRIMARY_BG, // brand/primary-bg
    colorInfo: PRIMARY, // info
    colorInfoBg: '#EEF1FF', // info-bg
    colorInfoBorder: PRIMARY, // info-border
    colorSuccess: '#1F7A4A',
    colorSuccessBg: '#EEF7F1',
    colorSuccessBorder: '#1F7A4A',
    colorSuccessText: '#1F7A4A',
    colorWarning: '#F2C230', // attention: a fill, never a text colour
    colorWarningBg: '#FFF6D6',
    colorWarningBorder: INK,
    colorWarningText: '#5C4300',
    colorError: '#C4282D',
    colorErrorHover: '#A31F24',
    colorErrorText: '#C4282D',
    colorErrorBg: '#FDF1F1',
    colorErrorBorder: '#C4282D',
    colorText: INK, // text/primary
    colorTextSecondary: TEXT_SECONDARY, // text/secondary
    colorTextTertiary: TEXT_LABEL,
    colorTextDescription: TEXT_LABEL, // labels of a value
    colorTextPlaceholder: '#646B87',
    colorTextLightSolid: '#FFFFFF', // text/inverse
    colorBorder: INK, // border of a control
    colorBorderDisabled: RULE,
    colorBorderSecondary: RULE, // lines between rows
    colorBgContainer: '#FFFFFF', // bg/container
    colorBgLayout: '#FFFFFF', // bg/layout: white paper
    colorFillAlter: PLATE, // bg/subtle

    // Text styles (Inter)
    fontFamily:
      "Inter, -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, 'Helvetica Neue', Arial, sans-serif",
    fontSize: 14, // Body 14/22
    fontSizeSM: 12, // Small 12/20
    fontSizeHeading1: 30, // H1 30/36, in the heading font
    lineHeightHeading1: 36 / 30,
    fontSizeHeading2: 20, // H2 20/28
    lineHeightHeading2: 28 / 20,
    fontSizeHeading3: 16, // H3 16/24
    lineHeightHeading3: 24 / 16,

    // Square corners and drawn lines: 4 px everywhere, 2 px on small marks; lines 1.5 px
    borderRadius: 4,
    borderRadiusLG: 4,
    borderRadiusSM: 2,
    borderRadiusXS: 2,
    lineWidth: 1.5,

    // Controls: 44 px high, 32 px for the small size
    controlHeight: 44,
    controlHeightSM: 32,
    controlHeightLG: 48,
    controlInteractiveSize: 18, // checkbox and radio

    // Effect styles
    boxShadowTertiary: `0 0 0 1.5px ${INK}`, // shadow/card: the outline of a card, not a shadow
    boxShadowSecondary: '0 6px 16px 0 rgba(14, 22, 48, 0.16)', // shadow/popup
    controlOutline: 'rgba(47, 79, 224, 0.22)', // focus-ring
    controlOutlineWidth: 2,
  },
  components: {
    // Web/App Shell: Sider 224 + Header 72
    Layout: {
      headerHeight: 72,
      headerPadding: '0 28px',
      headerBg: 'transparent',
      siderBg: '#FFFFFF',
    },
    // The options of a dropdown stay compact, so that eight of them fit without scrolling
    Select: { optionHeight: 32, optionPadding: '5px 12px' },
    // Drawn, not raised: no shadow under a button
    Button: { fontWeight: 600, primaryShadow: 'none', defaultShadow: 'none', dangerShadow: 'none' },
    // Web/Menu Item: full width × 44, square, no gap; selected = solid brand/primary with white text
    Menu: {
      itemHeight: 44,
      itemBorderRadius: 0,
      itemMarginInline: 0,
      itemMarginBlock: 0,
      itemPaddingInline: 16,
      iconMarginInlineEnd: 10,
      itemColor: TEXT_SECONDARY,
      itemHoverBg: PLATE,
      itemSelectedBg: PRIMARY,
      itemSelectedColor: '#FFFFFF',
      activeBarBorderWidth: 0,
    },
    // Web/Table/Header Cell + Cell: padding 12, header on bg/subtle with Semi Bold titles and no lines between them;
    // a sorted column is not tinted (Figma has no sort highlight).
    Table: {
      cellPaddingBlock: 12,
      cellPaddingInline: 12,
      headerBg: PLATE, // bg/subtle
      headerColor: TEXT_SECONDARY,
      headerSplitColor: 'transparent',
      rowHoverBg: PLATE,
      headerSortActiveBg: PLATE,
      headerSortHoverBg: PRIMARY_BG,
      bodySortBg: 'transparent',
      fontWeightStrong: 600,
    },
    // Web/Tabs: the tabs of a page are index cards (type "card"); tabs inside a card or a dialog are a plain line
    Tabs: {
      cardBg: '#E4E8F4',
      cardGutter: 6,
      cardHeight: 46,
      cardPadding: '10.5px 18px',
      itemColor: TEXT_SECONDARY,
      itemSelectedColor: INK,
      colorBorderSecondary: INK,
    },
    // Web/Alert: the tint and the icon say the kind, the outline is always navy
    Alert: {
      defaultPadding: '12px 14px',
      colorInfoBorder: INK,
      colorSuccessBorder: INK,
      colorErrorBorder: INK,
      colorWarning: '#5C4300', // the icon
    },
    // Web/Toast: white on navy, whatever the kind
    Message: {
      contentBg: INK,
      contentPadding: '12px 18px',
      colorText: '#FFFFFF',
      colorTextHeading: '#FFFFFF',
      colorSuccess: '#FFFFFF',
      colorError: '#FFFFFF',
      colorInfo: '#FFFFFF',
      colorWarning: '#FFFFFF',
    },
    Segmented: {
      trackBg: '#FFFFFF',
      trackPadding: 0,
      itemColor: TEXT_SECONDARY,
      itemSelectedBg: INK,
      itemSelectedColor: '#FFFFFF',
    },
    Typography: { titleMarginTop: 0, titleMarginBottom: 0 },
  },
};
