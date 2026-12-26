const wholeNumber = new Intl.NumberFormat('en-US', { maximumFractionDigits: 0 })
const twoDecimals = new Intl.NumberFormat('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
const dateAndTime = new Intl.DateTimeFormat('en-GB', { dateStyle: 'medium', timeStyle: 'short' })

/** 77175.79 -> "77,176" */
export const whole = (n: number) => wholeNumber.format(n)

/** 1234.5 -> "1,234.50" */
export const money = (n: number) => twoDecimals.format(n)

/** 0.8652 -> "86.5%" */
export const percent = (probability: number) => (probability * 100).toFixed(1) + '%'

/** "26 Dec 2026, 14:30", in the visitor's time zone */
export const dateTime = (iso: string) => dateAndTime.format(new Date(iso))

/** plural(1, 'month') -> "1 month", plural(3, 'month') -> "3 months" */
export const plural = (n: number, word: string) => `${whole(n)} ${n === 1 ? word : word + 's'}`
