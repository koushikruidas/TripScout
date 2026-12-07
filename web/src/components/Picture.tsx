'use client';

import Image, { type ImageProps } from 'next/image';
import { useEffect, useRef, useState } from 'react';

/** A photo that shows the placeholder until it has arrived, then fades in. Without JavaScript it simply loads. */
export function Picture({ frame, src, alt, ...image }: ImageProps & { frame: string }) {
  const ref = useRef<HTMLImageElement>(null);
  const [state, setState] = useState<'initial' | 'waiting' | 'done'>('initial');
  // Only hide a picture that is still on its way: one already in the browser's cache must not blink.
  useEffect(() => { setState((s) => (s === 'done' ? s : ref.current?.complete ? 'done' : 'waiting')); }, []);
  return (
    <span className={`photo ${state === 'done' ? '' : 'photo-loading'} ${frame}`}>
      <Image {...image} ref={ref} src={src} alt={alt} onLoad={() => setState('done')} onError={() => setState('done')}
        className={`object-cover transition-opacity duration-500 motion-reduce:transition-none ${state === 'waiting' ? 'opacity-0' : 'opacity-100'}`} />
    </span>
  );
}
