'use client';

import { useTranslations } from 'next-intl';

/* Page skeletons, shown while a page's data is on its way. Each mirrors the layout it stands in for. */

const Bar = ({ className }: { className: string }) => <span className={`skeleton ${className}`} />;
const Art = ({ className }: { className: string }) => <span className={`skeleton photo photo-loading ${className}`} />;
const many = (n: number) => Array.from({ length: n }, (_, i) => i);

function Loading({ className, children }: { className: string; children: React.ReactNode }) {
  const t = useTranslations('common');
  return (
    <div role="status" className={`min-h-screen ${className}`}>
      <span className="sr-only">{t('loading')}</span>
      {children}
    </div>
  );
}

const Heading = () => (
  <div className="flex flex-col gap-3">
    <Bar className="h-10 w-3/4 max-w-md md:h-12" />
    <Bar className="h-4 w-1/2 max-w-xs" />
  </div>
);

const Back = () => <Bar className="h-12 w-40 !rounded-control" />;

const TourRow = () => (
  <div className="ts-card flex flex-col gap-4 p-4 md:flex-row">
    <Art className="h-44 !rounded-photo md:h-auto md:min-h-[190px] md:w-[230px] md:shrink-0" />
    <div className="flex flex-1 flex-col gap-3">
      <Bar className="h-3 w-40" /><Bar className="h-7 w-4/5" /><Bar className="h-4 w-1/2" />
      <div className="flex gap-2">{many(3).map((i) => <Bar key={i} className="h-7 w-16 !rounded-full" />)}</div>
    </div>
    <div className="flex flex-col justify-between gap-3 border-t border-line pt-3 md:w-[250px] md:border-l md:border-t-0 md:pl-4 md:pt-0">
      <div className="flex flex-col gap-2"><Bar className="h-7 w-28" /><Bar className="h-3 w-36" /></div>
      <Bar className="h-12 w-full !rounded-control" />
    </div>
  </div>
);

const Tiles = ({ ratio }: { ratio: string }) => (
  <div className="grid grid-cols-2 gap-4 lg:grid-cols-4 lg:gap-6">
    {many(4).map((i) => (
      <div key={i} className="flex flex-col gap-3">
        <Art className={`${ratio} !rounded-card`} /><Bar className="h-6 w-2/3" /><Bar className="h-4 w-1/2" />
      </div>
    ))}
  </div>
);

export const HomeSkeleton = () => (
  <Loading className="wrap flex flex-col gap-8 pt-8 md:pt-16">
    <div className="flex flex-col justify-between gap-6 md:flex-row md:items-end">
      <div className="flex w-full max-w-3xl flex-col gap-4">
        <Bar className="h-3 w-56" />
        <Bar className="h-8 w-full md:h-16" /><Bar className="h-8 w-11/12 md:h-16" /><Bar className="h-8 w-1/2 md:h-16" />
      </div>
      <div className="flex w-full max-w-sm flex-col gap-3"><Bar className="h-4 w-full" /><Bar className="h-4 w-full" /><Bar className="h-4 w-2/3" /></div>
    </div>
    <div className="relative">
      <Art className="h-52 !rounded-hero md:h-[440px]" />
      {/* the search card: stacked over the photo's lower edge on a phone, one row on wider screens */}
      <div className="ts-card ts-raised relative -mt-8 grid gap-3 p-3 md:absolute md:inset-x-10 md:-bottom-11 md:mt-0 md:grid-cols-[1fr_1fr_1fr_auto]">
        {many(3).map((i) => <div key={i} className="flex flex-col gap-2"><Bar className="h-3 w-16" /><Bar className="h-12 w-full !rounded-control" /></div>)}
        <Bar className="h-14 w-full self-end !rounded-control md:w-32" />
      </div>
    </div>
    <div className="md:pt-14"><Tiles ratio="aspect-[4/5]" /></div>
  </Loading>
);

export const TourSkeleton = () => (
  <Loading className="wrap flex flex-col gap-6 pb-24 pt-6 md:pb-0">
    <Back />
    <Art className="h-52 !rounded-card md:h-[380px]" />
    <div className="grid gap-8 lg:grid-cols-[1fr_360px]">
      <div className="flex min-w-0 flex-col gap-8">
        <div className="flex flex-col gap-3">
          <Bar className="h-4 w-48" /><Bar className="h-9 w-full md:h-14 md:w-4/5" /><Bar className="h-9 w-2/3 md:hidden" />
          <div className="flex flex-wrap gap-2">{many(3).map((i) => <Bar key={i} className="h-7 w-24 !rounded-full" />)}</div>
        </div>
        <div className="flex flex-wrap gap-2">{['w-28', 'w-36', 'w-32'].map((w) => <Bar key={w} className={`h-12 !rounded-control ${w}`} />)}</div>
        <div className="flex flex-col gap-4">
          <Bar className="h-8 w-40" />{many(3).map((i) => <Bar key={i} className="h-20 w-full" />)}
        </div>
      </div>
      <Bar className="h-64 !rounded-card" />
    </div>
    {/* the phone's contact bar */}
    <div className="fixed inset-x-0 bottom-0 z-10 flex items-center justify-between gap-3 border-t border-line bg-white p-3 md:hidden">
      <div className="flex flex-col gap-2"><Bar className="h-5 w-24" /><Bar className="h-3 w-14" /></div>
      <Bar className="h-14 w-44 !rounded-control" />
    </div>
  </Loading>
);

export const SearchSkeleton = () => (
  <Loading className="wrap grid content-start gap-6 pt-6 md:grid-cols-[260px_1fr] md:gap-8 md:pt-10">
    <Bar className="h-16 !rounded-card md:h-96" />
    <div className="flex min-w-0 flex-col gap-6">
      <Heading />
      <div className="flex flex-wrap gap-2">{['w-14', 'w-24', 'w-32'].map((w) => <Bar key={w} className={`h-12 !rounded-control ${w}`} />)}</div>
      <Bar className="h-20 !rounded-control md:h-12" />
      {many(3).map((i) => <TourRow key={i} />)}
    </div>
  </Loading>
);

/** Destination page: back, wide photo, name, then tours. */
export const PlaceSkeleton = () => (
  <Loading className="wrap flex flex-col gap-8 pt-8">
    <Back />
    <Art className="h-52 !rounded-hero md:h-[420px]" />
    <Heading />
    {many(2).map((i) => <TourRow key={i} />)}
  </Loading>
);

export const GridSkeleton = () => (
  <Loading className="wrap flex flex-col gap-6 pt-8">
    <Heading /><Tiles ratio="aspect-[3/2]" /><Tiles ratio="aspect-[3/2]" />
  </Loading>
);

export const OperatorsSkeleton = () => (
  <Loading className="wrap flex flex-col gap-6 pt-8">
    <Heading />
    <Bar className="h-20 !rounded-card" />
    <div className="grid gap-4 md:grid-cols-2">{many(4).map((i) => <Bar key={i} className="h-48 !rounded-card" />)}</div>
  </Loading>
);

export const ListSkeleton = () => (
  <Loading className="wrap flex flex-col gap-6 pt-8">
    <Heading />{many(3).map((i) => <TourRow key={i} />)}
  </Loading>
);

export const TextSkeleton = () => (
  <Loading className="wrap flex max-w-3xl flex-col gap-4 pt-8">
    <Heading />{many(6).map((i) => <Bar key={i} className="h-4 w-full" />)}
  </Loading>
);
