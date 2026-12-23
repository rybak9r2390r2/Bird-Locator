declare module 'geomagnetism' {
  const g: { model(d?: Date, o?: { allowOutOfBoundsModel?: boolean }): { point(p: [number, number]): { decl: number } } };
  export default g;
}
