// Most existing component fonts are in px. Scale just the font size, leaving
// the original units, component bounds, and user-selected reader sizes alone.
export default {
  plugins: [
    {
      postcssPlugin: 'shiwen-text-size',
      Declaration(decl) {
        if (!['font-size', 'font'].includes(decl.prop) || decl.value.includes('--sw-type-size'))
          return
        const file = decl.source?.input.file || ''
        if (!/[\\/]src[\\/]/.test(file) || file.includes('node_modules')) return
        const size = /(^|\s)(\d*\.?\d+px)(?=[/\s]|$)/
        if (size.test(decl.value))
          decl.value = decl.value.replace(size, '$1calc($2 * var(--sw-type-size, 1))')
      },
    },
  ],
}
