package general;

import java.util.Random;

public class RandomInstance
{
	public static Instance generate(int dimension, int points, int clusters, double dispersion)
	{
		return generate(dimension, points, clusters, dispersion, 0);
	}
	
	public static Instance generate(int dimension, int points, int clusters, double dispersion, int seed)
	{
		Random random = new Random(seed);
		String name = "R(" + dimension + "," + points + "," + clusters + "," + dispersion + "," + seed + ")";
		Instance instance = new Instance(name, 2, clusters);
		
		Point[] centroids = new Point[2*clusters];
		
		for(int i=0; i<2*clusters; ++i)
			centroids[i] = randomPoint(random, 0, i / clusters, dimension, 2);
		
		for(int i=0; i<points; ++i)
		{
			int j = random.nextInt(2*clusters);
			
			Point point = randomPoint(random, i+1, j / clusters, dimension, dispersion);
			point.sum(centroids[j]);
			instance.add(point);
		}
		
//		Point point = randomPoint(random, points, 1, dimension, dispersion);
//		point.sum(centroids[0]);
//		instance.add(point);

		return instance;
	}
	
	public static void addOutliers(Instance instance, int points, int seed)
	{
		int dimension = instance.getDimension();
		int classes = instance.getClasses();
		Random random = new Random(seed);
		
		double[] infRange = new double[dimension];
		double[] supRange = new double[dimension];

		for(int t=0; t<dimension; ++t)
		{
			infRange[t] = instance.min(t);
			supRange[t] = instance.max(t);
		}
		
		for(int i=0; i<points; ++i)
			instance.add(randomPoint(random, instance.getPoints()+1, random.nextInt(classes), infRange, supRange));
	}
	
	private static Point randomPoint(Random random, int id, int classID, int dimension, double range)
	{
		Point ret = new Point(id, classID, dimension);
		
		for(int t=0; t<dimension; ++t)
			ret.set(t, range * random.nextDouble() - range / 2);
		
		return ret;
	}
	
	private static Point randomPoint(Random random, int id, int classID, double[] infRange, double[] supRange)
	{
		int dimension = infRange.length;
		Point ret = new Point(id, classID, dimension);
		
		for(int t=0; t<dimension; ++t)
			ret.set(t, infRange[t] + random.nextDouble() * (supRange[t] - infRange[t]));
		
		return ret;
	}
}
