/**
 * 展示层格式化工具：只把接口返回的空值转成统一文案，不改变任何业务数据和接口调用。
 */

/** 空值统一判断：null / undefined / 空字符串（含纯空白）。 */
function isBlank(value) {
  return value === null || value === undefined || (typeof value === 'string' && value.trim() === '')
}

/**
 * 缺失值统一展示。
 * 默认“未公布”用于录取人数、批次线、线差、控制线等业务数值；
 * 批次、专业组、选科要求等非数值字段可传入“暂无”。
 */
export function display(value, fallback = '未公布') {
  return isBlank(value) ? fallback : value
}

/** ISO 时间字符串（如 2026-12-10T09:49:19）→ 2026-12-10 09:49:19。 */
export function formatDateTime(value) {
  if (isBlank(value)) return '—'
  const matched = String(value).match(/^(\d{4}-\d{2}-\d{2})[T ](\d{2}:\d{2}:\d{2})/)
  return matched ? `${matched[1]} ${matched[2]}` : String(value)
}
