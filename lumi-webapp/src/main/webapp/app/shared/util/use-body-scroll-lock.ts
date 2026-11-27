import { useLayoutEffect } from 'react';

let lockCount = 0;
let previousBodyOverflow = '';
let previousRootOverflow = '';

export const useBodyScrollLock = (locked = true) => {
  useLayoutEffect(() => {
    if (!locked) return;

    if (lockCount === 0) {
      previousBodyOverflow = document.body.style.overflow;
      previousRootOverflow = document.documentElement.style.overflow;
      document.body.style.overflow = 'hidden';
      document.documentElement.style.overflow = 'hidden';
    }
    lockCount += 1;

    return () => {
      lockCount -= 1;
      if (lockCount === 0) {
        document.body.style.overflow = previousBodyOverflow;
        document.documentElement.style.overflow = previousRootOverflow;
      }
    };
  }, [locked]);
};
